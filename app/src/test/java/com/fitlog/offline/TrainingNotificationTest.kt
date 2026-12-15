package com.fitlog.offline

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.feature.training.*
import com.fitlog.offline.settings.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],qualifiers="w411dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingNotificationTest {
    private lateinit var app:FitLogApplication
    private lateinit var repo:FitLogRepository
    private lateinit var settings:SettingsRepository
    private lateinit var before:UserSettings
    private val prefs get()=app.getSharedPreferences("training_notice_device",Context.MODE_PRIVATE)
    private val controller get()=app.trainingNotifications
    private val commands get()=TrainingSessionCommands(repo,DeviceWorkoutClock(app))
    @Before fun setup():Unit=runBlocking {
        app=ApplicationProvider.getApplicationContext()
        withTimeout(20_000){app.seedState.first{it !is SeedState.Loading}}
        assertTrue(app.seedState.value is SeedState.Ready)
        repo=FitLogRepository(app.database);settings=SettingsRepository(app);before=settings.settings.first()
        controller.invalidate();repo.dao.clearWorkouts();prefs.edit().clear().commit()
        settings.update(UserSettings(trainingLockScreenEnabled=true))
    }
    @After fun cleanup():Unit=runBlocking {
        controller.invalidate();repo.dao.clearWorkouts();settings.update(before)
    }
    private suspend fun exercise(workout:Long,name:String="卧推",bodyweight:Boolean=false):Long {
        val ex=repo.saveCustomExercise(ExerciseEntity("notice-${System.nanoTime()}",name,primaryMuscle="胸",equipment="哑铃",movementPattern="推",bodyweight=bodyweight,recordType=if(bodyweight)"自重×次数"else "重量×次数"))
        return repo.addExercise(workout,ex.id)
    }
    private suspend fun set(exercise:Long):Long=repo.addSet(exercise).also{repo.updateSetWeight(it,22.5);repo.updateSetReps(it,10)}
    private suspend fun action(workout:Long,operation:String):NoticeAction {
        val current=commands.snapshot(workout)!!
        val item=current.items.firstOrNull{it.key==prefs.getString("focus",null)}?:current.items.firstOrNull()
        return NoticeAction(prefs.getString("token",null)!!,workout,current.representative?.id?:0,item?.key?:"",operation)
    }
    private fun notification():Notification=app.getSystemService(NotificationManager::class.java).activeNotifications.first{it.id==TrainingNotifications.ID}.notification
    private fun applied(expanded:Boolean,context:Context=app):View {
        val n=notification();return (if(expanded)n.bigContentView else n.contentView).apply(context,FrameLayout(context))
    }
    private fun text(root:View,id:Int)=root.findViewById<TextView>(id).text.toString()

    @Test fun dismissalIsNotBlockedByEarlierUnsavedEditorWrites()=runBlocking {
        val w=repo.startWorkout(day=100);set(exercise(w));controller.enter(w)
        val queue=app.writeStore.queue("training")
        var fail=true
        queue.submit{if(fail)error("模拟应用内未保存写入")}
        assertTrue(runCatching{queue.flush()}.isFailure)
        try {
            controller.dispatch(action(w,"dismiss"));controller.enter(w)
            assertTrue(app.getSystemService(NotificationManager::class.java).activeNotifications.none{it.id==TrainingNotifications.ID})
        }finally{fail=false;queue.retry();queue.flush()}
    }

    @Test fun hiddenWarmupIsSkippedAndCompletionMatchesVisibleEditorSelection()=runBlocking {
        val w=repo.startWorkout(day=100);val e=exercise(w);val warmup=set(e);val working=set(e);val other=set(exercise(w,"划船"))
        repo.updateSetDetails(repo.dao.trainingSet(warmup)!!.copy(setType="热身组"))
        settings.update(settings.settings.first().copy(showWarmup=false))
        controller.enter(w)
        assertEquals("$working:0",prefs.getString("focus",null))
        val token=prefs.getString("token",null)!!
        controller.dispatch(NoticeAction(token,w,working,"$working:0","complete"))
        assertTrue(repo.dao.trainingSet(working)!!.completed);assertFalse(repo.dao.trainingSet(warmup)!!.completed)
        assertEquals("$other:0",prefs.getString("focus",null))
        controller.dispatch(NoticeAction(token,w,other,"$other:0","complete"))
        assertEquals("当前可见组已完成",text(applied(false),R.id.notice_name))
        assertFalse(repo.dao.trainingSet(warmup)!!.completed)
    }

    @Test fun recreatedControllerUsesPersistedSessionAndStillRejectsInvalidatedToken()=runBlocking {
        val w=repo.startWorkout(day=100);val id=set(exercise(w));controller.enter(w)
        val before=action(w,"reps_plus")
        val encoded=before.intent(app).toUri(0)
        val recreated=TrainingNotifications(app)
        try {
            recreated.dispatch(NoticeAction.parse(android.content.Intent.parseUri(encoded,0))!!)
            assertEquals(11,repo.dao.trainingSet(id)!!.reps)
            recreated.invalidate()
            controller.dispatch(before)
            assertEquals(11,repo.dao.trainingSet(id)!!.reps)
        }finally{recreated.close()}
    }

    @Test fun ordinaryActionsAdvanceAcrossExercisesRejectOldButtonsAndStopWithoutAddingSets()=runBlocking {
        val w=repo.startWorkout(day=100);val e=exercise(w);val first=set(e);val second=set(e);val other=set(exercise(w,"划船"))
        controller.enter(w)
        val stale=action(w,"complete")
        repeat(10){controller.dispatch(action(w,"weight_plus"))}
        assertEquals(47.5,repo.dao.trainingSet(first)!!.weightKg!!,0.0)
        controller.dispatch(stale)
        assertTrue(repo.dao.trainingSet(first)!!.completed)
        val published=notification()
        assertEquals(published.contentView.apply(app,FrameLayout(app)).findViewById<Chronometer>(R.id.notice_timer).base,published.bigContentView.apply(app,FrameLayout(app)).findViewById<Chronometer>(R.id.notice_timer).base)
        assertEquals(second,commands.snapshot(w)!!.representative!!.id)
        repeat(3){controller.dispatch(stale)}
        assertFalse(repo.dao.trainingSet(second)!!.completed)
        controller.dispatch(action(w,"complete"));assertEquals(other,commands.snapshot(w)!!.representative!!.id)
        val anchor=repo.dao.runtimeOnce(w)!!.anchorSetId
        controller.dispatch(action(w,"reps_plus"));assertEquals(anchor,repo.dao.runtimeOnce(w)!!.anchorSetId)
        assertEquals(11,repo.dao.trainingSet(other)!!.reps)
        controller.dispatch(action(w,"complete"))
        assertNull(commands.snapshot(w)!!.representative)
        assertEquals(3,repo.dao.allSets().size);assertFalse(repo.dao.workout(w)!!.completed)
        val root=applied(false)
        assertEquals("已建组全部完成",text(root,R.id.notice_name));assertEquals(View.GONE,root.findViewById<View>(R.id.notice_complete).visibility)
    }
    @Test fun complexItemsSwitchWithoutCompletingAndMissingInputLocatesMember()=runBlocking {
        val longName="上斜哑铃卧推长名称测试".repeat(3)
        val w=repo.startWorkout(day=100);val a=exercise(w,longName);val b=exercise(w,"俯卧撑",true)
        repo.dao.updateWorkoutExercise(repo.dao.workoutExercise(a)!!.copy(supersetGroupId="notice-super"))
        repo.dao.updateWorkoutExercise(repo.dao.workoutExercise(b)!!.copy(supersetGroupId="notice-super"))
        repo.addSupersetRound(w,"notice-super")
        val rows=repo.dao.allSets();val first=rows.first{it.workoutExerciseId==a}
        repo.updateSetWeight(first.id,20.0);repo.updateSetReps(first.id,10)
        controller.enter(w)
        val context=app.createConfigurationContext(Configuration(app.resources.configuration).apply{fontScale=1.8f})
        val root=applied(true,context)
        val density=context.resources.displayMetrics.density
        root.measure(View.MeasureSpec.makeMeasureSpec((256*density).toInt(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        root.layout(0,0,root.measuredWidth,root.measuredHeight)
        val title=root.findViewById<TextView>(R.id.notice_name)
        assertTrue(title.layout.lineCount<=4)
        assertEquals(longName.length,title.layout.getLineEnd(title.layout.lineCount-1))
        assertTrue("复杂组通知高度 ${root.height/density}dp 超出系统限制",root.height/density<=252)
        controller.dispatch(action(w,"complete"))
        assertTrue(repo.dao.allSets().none{it.completed})
        assertTrue(text(applied(false),R.id.notice_score).contains("请展开补全"))
        assertEquals(rows.first{it.workoutExerciseId==b}.id.toString()+":0",prefs.getString("focus",null))
        controller.dispatch(action(w,"reps_plus"))
        val oldMember=action(w,"reps_plus")
        controller.dispatch(action(w,"previous"));assertTrue(repo.dao.allSets().none{it.completed})
        controller.dispatch(oldMember) // stale member button must not modify either member.
        assertEquals(1,repo.dao.trainingSet(rows.first{it.workoutExerciseId==b}.id)!!.reps)
        controller.dispatch(action(w,"complete"))
        assertTrue(repo.dao.allSets().all{it.completed})
        assertEquals(1,repo.dao.allSets().map{it.completionSequence}.distinct().size)
    }
    @Test fun descendingRoundsAdjustActualRoundAndCompleteWholeGroup()=runBlocking {
        val w=repo.startWorkout(day=100);val e=exercise(w);val id=repo.addSet(e)
        repo.updateSetDetails(repo.dao.trainingSet(id)!!.copy(setType="递减组"))
        val first=repo.addSetRound(id);val second=repo.addSetRound(id)
        repo.setRoundWeight(first,30.0);repo.setRoundReps(first,8)
        repo.setRoundWeight(second,20.0);repo.setRoundReps(second,10)
        controller.enter(w);controller.dispatch(action(w,"next"));controller.dispatch(action(w,"weight_minus"))
        assertEquals(17.5,repo.dao.setRoundsOnce(id).last().weightKg!!,0.0)
        assertEquals(30.0,repo.dao.setRoundsOnce(id).first().weightKg!!,0.0)
        assertFalse(repo.dao.trainingSet(id)!!.completed)
        controller.dispatch(action(w,"complete"));assertTrue(repo.dao.trainingSet(id)!!.completed)
    }
    @Test fun storageFailureDoesNotAdvanceAndRetrySavesOnce()=runBlocking {
        val w=repo.startWorkout(day=100);val e=exercise(w);val first=set(e);val second=set(e);controller.enter(w)
        app.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER notice_write_failure BEFORE UPDATE ON training_sets BEGIN SELECT RAISE(ABORT,'test write failure'); END")
        try {
            controller.dispatch(action(w,"complete"))
            assertFalse(repo.dao.trainingSet(first)!!.completed)
            assertEquals(first,commands.snapshot(w)!!.representative!!.id)
            assertEquals(View.VISIBLE,applied(true).findViewById<View>(R.id.notice_retry).visibility)
        }finally{app.database.openHelper.writableDatabase.execSQL("DROP TRIGGER notice_write_failure")}
        controller.dispatch(action(w,"retry"))
        assertTrue(repo.dao.trainingSet(first)!!.completed);assertFalse(repo.dao.trainingSet(second)!!.completed)
        assertEquals(second,commands.snapshot(w)!!.representative!!.id)
    }
    @Test fun dismissalInvalidationAndHistoryNeverRearmOldButtons()=runBlocking {
        val w=repo.startWorkout(day=100);val id=set(exercise(w));controller.enter(w)
        val old=action(w,"complete")
        controller.dispatch(action(w,"dismiss"));controller.enter(w)
        assertTrue(app.getSystemService(NotificationManager::class.java).activeNotifications.none{it.id==TrainingNotifications.ID})
        controller.enter(w,force=true);controller.dispatch(old);assertFalse(repo.dao.trainingSet(id)!!.completed)
        controller.invalidate();controller.dispatch(old);assertFalse(repo.dao.trainingSet(id)!!.completed)
        repo.finishWorkout(w);controller.enter(w,force=true)
        assertTrue(app.getSystemService(NotificationManager::class.java).activeNotifications.none{it.id==TrainingNotifications.ID})
    }

    @Test fun compactAndExpandedKeepInformationAlignedAndControlsReachable()=runBlocking {
        val w=repo.startWorkout(day=100);val id=set(exercise(w,"上斜哑铃卧推"));controller.enter(w)
        for(width in listOf(320,360,411))for(scale in listOf(1f,1.8f))for(night in listOf(false,true)){
            val config=Configuration(app.resources.configuration).apply{fontScale=scale;uiMode=if(night)Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO}
            val context=app.createConfigurationContext(config)
            val roots=listOf(applied(false,context),applied(true,context))
            val px=((width-64)*context.resources.displayMetrics.density).toInt()
            roots.forEach{it.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));it.layout(0,0,px,it.measuredHeight)}
            for(viewId in listOf(R.id.notice_name,R.id.notice_score,R.id.notice_progress,R.id.notice_timer,R.id.notice_complete)){
                val positions=roots.map{root->IntArray(2).also{root.findViewById<View>(viewId).getLocationOnScreen(it)}}
                assertArrayEquals("$width/$scale/$night/$viewId",positions[0],positions[1])
            }
            assertNull(roots[0].findViewById<View>(R.id.notice_adjust))
            val dp=context.resources.displayMetrics.density
            assertEquals(48f,roots[0].height/dp,1f)
            for(viewId in listOf(R.id.notice_complete,R.id.notice_weight_minus,R.id.notice_weight_plus,R.id.notice_reps_minus,R.id.notice_reps_plus)){
                val control=roots[1].findViewById<View>(viewId);assertTrue(control.width/dp>=48);assertTrue(control.height/dp>=48)
            }
            val score=roots[0].findViewById<TextView>(R.id.notice_score)
            assertTrue("$width/$scale",score.layout.getLineWidth(0)<=score.width+1)
        }
        // The real RemoteViews control must reach the manifest receiver, without opening an Activity.
        applied(true).findViewById<View>(R.id.notice_reps_plus).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        withTimeout(5000){while(repo.dao.trainingSet(id)!!.reps!=11)delay(30)}
    }
}
