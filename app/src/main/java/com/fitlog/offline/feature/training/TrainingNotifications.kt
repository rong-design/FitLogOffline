package com.fitlog.offline.feature.training

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import com.fitlog.offline.*
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.IntervalClock
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.settings.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

internal data class NoticeAction(val token:String,val workout:Long,val representative:Long,val item:String,val operation:String) {
    fun intent(context:Context)=Intent(context,TrainingNotificationReceiver::class.java).setAction("com.fitlog.offline.TRAINING_NOTICE")
        .setData(Uri.Builder().scheme("fitlog-notice").authority(token).appendPath(workout.toString()).appendPath(representative.toString()).appendPath(item).appendPath(operation).build())
    companion object {
        fun parse(intent:Intent):NoticeAction?=runCatching {
            require(intent.action=="com.fitlog.offline.TRAINING_NOTICE")
            val uri=requireNotNull(intent.data);require(uri.scheme=="fitlog-notice")
            val parts=uri.pathSegments;require(parts.size==4)
            NoticeAction(requireNotNull(uri.authority),parts[0].toLong(),parts[1].toLong(),parts[2],parts[3])
        }.getOrNull()
    }
}

/** Device-local notification session; never part of a portable backup. No background tick loop. */
// Commit on the IO dispatcher before exposing PendingIntents so cold receivers see a durable session.
@SuppressLint("ApplySharedPref")
internal class TrainingNotifications(private val app:FitLogApplication):AutoCloseable {
    companion object {
        const val ID=206
        const val CHANNEL="training_controls_v1"
        fun ensureChannel(context:Context){
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL,"训练记录控制",NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description="在锁屏与通知中心查看并记录当前训练组";setSound(null,null);enableVibration(false);setShowBadge(false);lockscreenVisibility=Notification.VISIBILITY_PUBLIC
                })
        }
        fun canPost(context:Context):Boolean {
            ensureChannel(context)
            return (Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)&&
                NotificationManagerCompat.from(context).areNotificationsEnabled()&&context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
        }
    }
    private val preferences=app.getSharedPreferences("training_notice_device",Context.MODE_PRIVATE)
    private val scope=CoroutineScope(SupervisorJob(app.appScope.coroutineContext[Job])+Dispatchers.IO)
    private val mutex=Mutex()
    private val pulses=Channel<Unit>(Channel.CONFLATED)
    private var observed:FitLogDatabase?=null
    private val observer=object:InvalidationTracker.Observer("workouts","workout_exercises","training_sets","training_set_rounds","workout_runtime_state"){
        override fun onInvalidated(tables:Set<String>){pulses.trySend(Unit)}
    }
    private var message:String?=null
    private var retry:NoticeAction?=null
    private var snapshot:NoticeSnapshot?=null
    init {
        scope.launch {
            app.seedState.first{it is SeedState.Ready}
            val settings=SettingsRepository(app)
            settings.settings.collect {
                mutex.withLock {
                    // An older queued emission must not revoke a just-enabled session.
                    if(!settings.settings.first().trainingLockScreenEnabled)stopLocked()
                    else if(preferences.getLong("workout",0)>0){attach();renderLocked()}
                }
            }
        }
        scope.launch {for(ignored in pulses){delay(60);mutex.withLock{renderLocked()}}}
    }
    override fun close(){scope.cancel();observed?.invalidationTracker?.removeObserver(observer);observed=null}
    private fun attach(){
        if(observed===app.database)return
        observed?.invalidationTracker?.removeObserver(observer)
        observed=app.database;app.database.invalidationTracker.addObserver(observer)
    }
    suspend fun enter(workoutId:Long,force:Boolean=false)=mutex.withLock {
        if(app.seedState.value !is SeedState.Ready||!SettingsRepository(app).settings.first().trainingLockScreenEnabled||!canPost(app))return@withLock
        val workout=app.database.dao().workout(workoutId)?:return@withLock
        if(workout.completed||workout.editing)return@withLock
        if(!force&&preferences.getLong("paused",0)==workoutId&&preferences.getLong("pausedStarted",0)==workout.startedAt)return@withLock
        if(force||preferences.getLong("workout",0)!=workoutId||preferences.getLong("started",0)!=workout.startedAt){
            preferences.edit().putLong("workout",workoutId).putLong("started",workout.startedAt).putString("token",UUID.randomUUID().toString()).remove("focus").remove("paused").remove("retry").remove("message").commit()
            message=null;retry=null
        }
        attach();renderLocked()
    }
    suspend fun invalidate()=mutex.withLock{stopLocked()}
    private fun stopLocked(keepPause:Boolean=false){
        if(!keepPause)preferences.edit().remove("paused").remove("pausedStarted").commit()
        preferences.edit().remove("workout").remove("token").remove("focus").remove("retry").remove("message").commit()
        snapshot=null;message=null;retry=null
        observed?.invalidationTracker?.removeObserver(observer);observed=null
        NotificationManagerCompat.from(app).cancel(ID)
    }
    suspend fun dispatch(action:NoticeAction){
        // Dismissal changes only the notification session; a failed data queue must not repost it.
        if(action.operation=="dismiss"){mutex.withLock{performLocked(action)};return}
        // Share ordering with all in-app training writes, including those pending at lock time.
        val queue=app.writeStore.queue("training")
        queue.submit {mutex.withLock{performLocked(action)}}
        try{queue.flush()}catch(error:Exception){
            if(error is CancellationException)throw error
            mutex.withLock{message="应用有未保存操作，请打开应用重试";renderLocked()}
        }
    }
    private suspend fun performLocked(incoming:NoticeAction){
        if(app.seedState.value !is SeedState.Ready||incoming.token!=preferences.getString("token",null)||incoming.workout!=preferences.getLong("workout",0))return
        if(!canPost(app)){stopLocked();return}
        if(!SettingsRepository(app).settings.first().trainingLockScreenEnabled){stopLocked();return}
        if(incoming.operation=="dismiss"){
            preferences.edit().putLong("paused",incoming.workout).putLong("pausedStarted",preferences.getLong("started",0)).commit();stopLocked(keepPause=true);return
        }
        val action=if(incoming.operation=="retry")preferences.getString("retry",null)?.let{NoticeAction.parse(Intent.parseUri(it,0))}?:return else incoming
        val repo=FitLogRepository(app.database);val commands=TrainingSessionCommands(repo,DeviceWorkoutClock(app),SettingsRepository(app).settings.first().showWarmup)
        try {
            repo.db.withTransaction {
                val current=commands.snapshot(action.workout)?:return@withTransaction
                if(current.workout.completed||current.workout.editing||current.workout.startedAt!=preferences.getLong("started",0))return@withTransaction
                if(current.representative?.id!=action.representative)return@withTransaction
                val focus=current.items.firstOrNull{it.key==preferences.getString("focus",null)}?:current.items.firstOrNull()?:return@withTransaction
                if(focus.key!=action.item)return@withTransaction
                val settings=SettingsRepository(app).settings.first()
                val step=settings.weightSteps[focus.exercise.exerciseId?:"exercise-${focus.exercise.id}"]?:2.5
                when(action.operation){
                    "previous","next"->{
                        val index=(current.items.indexOf(focus)+if(action.operation=="next")1 else -1).coerceIn(0,current.items.lastIndex)
                        preferences.edit().putString("focus",current.items[index].key).commit()
                    }
                    "complete"->commands.complete(action.representative,true)
                    "weight_minus","weight_plus"->if(!focus.bodyweight){
                        val delta=step*if(action.operation=="weight_plus")1 else -1
                        if(focus.round!=null)repo.adjustRoundWeight(focus.round.id,delta)else repo.adjustSetWeight(focus.set.id,delta)
                    }
                    "reps_minus","reps_plus"->{
                        val delta=if(action.operation=="reps_plus")1 else -1
                        if(focus.round!=null)repo.adjustRoundReps(focus.round.id,delta)else repo.adjustSetReps(focus.set.id,delta)
                    }
                    else->return@withTransaction
                }
            }
            message=null;retry=null;preferences.edit().remove("message").remove("retry").commit()
        }catch(error:Exception){
            if(error is CancellationException)throw error
            val validation=error is IllegalArgumentException
            val missing=if(validation)commands.snapshot(action.workout)?.items?.firstOrNull{it.missing!=null}else null
            message=if(validation)"请展开补全：${missing?.missing?:error.message}" else "保存失败，尚未切换训练组，请重试"
            retry=if(validation)null else action
            preferences.edit().putString("message",message).putString("retry",retry?.intent(app)?.toUri(0)).commit()
            missing?.let{preferences.edit().putString("focus",it.key).commit()}
        }
        renderLocked()
    }
    private suspend fun renderLocked(){
        val id=preferences.getLong("workout",0);if(id==0L||app.seedState.value !is SeedState.Ready)return
        if(!canPost(app)){stopLocked();return}
        val settings=SettingsRepository(app).settings.first()
        if(!settings.trainingLockScreenEnabled){stopLocked();return}
        val current=try{TrainingSessionCommands(FitLogRepository(app.database),DeviceWorkoutClock(app),settings.showWarmup).snapshot(id)}catch(error:Exception){
            if(error is CancellationException)throw error
            message="读取记录失败，请打开应用重试";snapshot
        }
        if(current==null||current.workout.completed||current.workout.editing||current.workout.startedAt!=preferences.getLong("started",0)){stopLocked();return}
        snapshot=current
        val persistedRetry=preferences.getString("retry",null)?.let{runCatching{NoticeAction.parse(Intent.parseUri(it,0))}.getOrNull()}
        if((persistedRetry!=null&&persistedRetry.representative!=current.representative?.id)||
            ((message?:preferences.getString("message",null))?.startsWith("请展开")==true&&current.items.all{it.missing==null})){
            message=null;retry=null;preferences.edit().remove("message").remove("retry").commit()
        }
        val item=current.items.firstOrNull{it.key==preferences.getString("focus",null)}?:current.items.firstOrNull()
        if(item!=null)preferences.edit().putString("focus",item.key).commit()
        val token=preferences.getString("token",null)?:return
        val representative=current.representative?.id?:0
        fun action(operation:String)=NoticeAction(token,id,representative,item?.key?:"",operation)
        val clock=DeviceWorkoutClock(app)
        val runtime=current.runtime
        val delta=runtime?.anchorWallMillis?.let{wall->
            if(clock.bootId()>=0&&runtime.anchorBootId==clock.bootId())clock.elapsedMillis()-(runtime.anchorElapsedMillis?:0)else clock.wallMillis()-wall
        }?.takeIf{it>=0}
        val timerBase=delta?.let{clock.elapsedMillis()-it}
        val collapsed=views(false,current,item,settings,timerBase,::action)
        val expanded=views(true,current,item,settings,timerBase,::action)
        val open=Intent(app,MainActivity::class.java).setAction("com.fitlog.offline.OPEN_TRAINING").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val content=PendingIntent.getActivity(app,ID,open,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title=item?.exercise?.exerciseNameSnapshot?:if(current.hasSets){if(settings.showWarmup)"已建组全部完成"else "当前可见组已完成"}else "暂无待完成组"
        val notification=NotificationCompat.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_training_notification).setContentTitle(title)
            .setContentText(if(item==null)"返回应用结束训练" else score(item,settings)).setContentIntent(content)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomContentView(collapsed).setCustomBigContentView(expanded)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS).setAutoCancel(false).setDeleteIntent(pending(action("dismiss"))).build()
        try{NotificationManagerCompat.from(app).notify(ID,notification)}catch(_:SecurityException){stopLocked()}
    }
    private fun pending(action:NoticeAction)=PendingIntent.getBroadcast(app,0,action.intent(app),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun score(item:NoticeItem,settings:UserSettings):String {
        val load=if(item.bodyweight)"自重"else (if(item.exercise.perSideSnapshot==true||item.set.perSideWeight)"每侧 "else "")+preciseNumber(item.weight?.let{UnitConversions.weightFromKg(it,settings.weightUnit)})+" ${settings.weightUnit}"
        return "$load × ${item.reps?:"—"} 次"
    }
    private fun views(expanded:Boolean,current:NoticeSnapshot,item:NoticeItem?,settings:UserSettings,timerBase:Long?,action:(String)->NoticeAction):RemoteViews {
        val view=RemoteViews(app.packageName,if(expanded)R.layout.training_notice_expanded else R.layout.training_notice_collapsed)
        val grouped=(current.group?.members?.size?:0)>1
        val scope=if(grouped)"完成本轮"else "完成本组"
        view.setTextViewText(R.id.notice_name,item?.exercise?.exerciseNameSnapshot?:if(!current.hasSets)"暂无待完成组"else if(settings.showWarmup)"已建组全部完成"else "当前可见组已完成")
        view.setTextViewText(R.id.notice_score,if(item==null)"返回应用查看训练" else score(item,settings))
        view.setContentDescription(R.id.notice_score,if(item==null)"无待完成组"else score(item,settings))
        view.setTextViewText(R.id.notice_progress,if(item==null)""else "${if(grouped)"超级组"else item.set.setType} ${current.ordinal}/${current.total}${if(grouped)"轮"else "组"}")
        view.setTextViewText(R.id.notice_complete,"✓\n$scope")
        view.setContentDescription(R.id.notice_complete,if(grouped)"完成本轮全部动作"else "完成本组全部轮次")
        view.setViewVisibility(R.id.notice_complete,if(item==null)View.GONE else View.VISIBLE)
        if(item!=null)view.setOnClickPendingIntent(R.id.notice_complete,pending(action("complete")))
        view.setChronometer(R.id.notice_timer,timerBase?:0,null,timerBase!=null)
        if(timerBase==null)view.setTextViewText(R.id.notice_timer,"—")
        val error=message?:preferences.getString("message",null)
        if(!expanded&&error!=null)view.setTextViewText(R.id.notice_score,if(error.startsWith("请展开"))"请展开补全数值"else "保存失败，请展开重试")
        if(expanded){
            view.setViewVisibility(R.id.notice_adjust,if(item==null)View.GONE else View.VISIBLE)
            view.setTextViewText(R.id.notice_weight_label,"${if(item?.exercise?.perSideSnapshot==true)"每侧重量"else "重量"} ${settings.weightUnit}")
            view.setViewVisibility(R.id.notice_weight_controls,if(item?.bodyweight==true)View.GONE else View.VISIBLE)
            val controls=mapOf(R.id.notice_weight_minus to "weight_minus",R.id.notice_weight_plus to "weight_plus",R.id.notice_reps_minus to "reps_minus",R.id.notice_reps_plus to "reps_plus",R.id.notice_previous to "previous",R.id.notice_next to "next")
            controls.forEach{(id,operation)->view.setOnClickPendingIntent(id,pending(action(operation)));view.setContentDescription(id,when(operation){"weight_minus"->"减少重量";"weight_plus"->"增加重量";"reps_minus"->"减少次数";"reps_plus"->"增加次数";"previous"->"上一项";else->"下一项"})}
            view.setViewVisibility(R.id.notice_navigation,if(current.items.size>1)View.VISIBLE else View.GONE)
            val index=current.items.indexOf(item)
            val memberIndex=current.group?.members?.indexOfFirst{it.id==item?.exercise?.id}?.plus(1)
            val position=(if(grouped)"超级组 · 动作 $memberIndex / ${current.group?.members?.size}" else item?.set?.setType.orEmpty())+
                (item?.round?.let{" · 第 ${it.roundIndex}/${current.items.count{row->row.set.id==item.set.id}} 轮"}?:"")
            view.setTextViewText(R.id.notice_position,position.trim().trimStart('·').trim())
            view.setBoolean(R.id.notice_previous,"setEnabled",index>0)
            view.setBoolean(R.id.notice_next,"setEnabled",index<current.items.lastIndex)
            val detail=error?:if(grouped)"完成本轮：同轮全部动作"else if(item?.round!=null)"完成本组：全部递增／递减轮次"else item?.set?.setType
            view.setTextViewText(R.id.notice_message,detail)
            view.setViewVisibility(R.id.notice_message,if(detail.isNullOrBlank())View.GONE else View.VISIBLE)
            view.setViewVisibility(R.id.notice_retry,if(preferences.getString("retry",null)!=null)View.VISIBLE else View.GONE)
            if(preferences.getString("retry",null)!=null){view.setViewVisibility(R.id.notice_adjust,View.GONE);view.setViewVisibility(R.id.notice_navigation,View.GONE)}
            view.setOnClickPendingIntent(R.id.notice_retry,pending(action("retry")))
        }
        return view
    }
}

class TrainingNotificationReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val action=NoticeAction.parse(intent)?:return
        val result=goAsync();val app=context.applicationContext as FitLogApplication
        app.appScope.launch {
            try{withTimeout(8500){app.seedState.first{it !is SeedState.Loading};app.trainingNotifications.dispatch(action)}}
            catch(_:Exception){ /* State and pending writes remain in Room; never crash the host for a receiver timeout. */ }
            finally{result.finish()}
        }
    }
}
