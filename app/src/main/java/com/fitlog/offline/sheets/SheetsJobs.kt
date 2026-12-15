package com.fitlog.offline.sheets

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import com.fitlog.offline.*
import com.fitlog.offline.data.*
import com.fitlog.offline.settings.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.TimeUnit

internal suspend fun FitLogDatabase.pauseLegacyConnection(){
    withTransaction{
        val dao=dao()
        val link=dao.link()?:return@withTransaction
        if(link.credentialId==null && (link.enabled||!link.pausedForAuth)){
            dao.sealVersions()
            dao.link(link.renew().copy(enabled=false,pausedForAuth=true,problem="个人授权已停用，请配置服务账号。"))
        }
    }
}

internal class SheetsJobs(private val app:FitLogApplication){
    private val vault=SheetsVault(app)
    private val gate=Mutex()

    suspend fun prepare(db:FitLogDatabase)=gate.withLock{
        db.pauseLegacyConnection()
        val link=db.dao().link()
        val id=link?.credentialId
        // A restore has no link. Clean up orphaned files after a crash between file and Room commits.
        runCatching{vault.retain(id)}
        if(link!=null && id!=null && !link.pausedForAuth){
            try{vault.read(id)}catch(_:VaultFailure){
                db.dao().link(link.renew().copy(enabled=false,pausedForAuth=true,problem="本机凭据不可用，请重新导入。"))
            }
        }
    }
    suspend fun accountEmail(link:SheetsLink)=withContext(Dispatchers.IO){
        link.credentialId?.let{runCatching{vault.read(it).email}.getOrNull()}
    }

    private val transfer=Mutex()
    @Volatile private var generation=0L
    @Volatile private var monitoring:Job?=null
    private val work get()=WorkManager.getInstance(app)
    private val tag="fitlog-sheets"
    private val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private fun valid(db:FitLogDatabase,gen:Long)=generation==gen&&app.seedState.value is SeedState.Ready&&app.database===db

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun observe()=gate.withLock{startWatching()}

    private suspend fun startWatching(){
        // The optional integration needs no long-lived Room observer while disconnected.
        if(app.database.dao().link()?.let{it.enabled&&!it.pausedForAuth&&it.credentialId!=null}!=true)return
        monitoring?.cancel()
        val db=app.database
        val dao=db.dao()
        monitoring=app.appScope.launch {
            dao.watchLink().map{it?.takeIf{l->l.enabled&&!l.pausedForAuth&&l.credentialId!=null}?.epoch}.distinctUntilChanged().collectLatest{epoch->
                if(epoch==null)return@collectLatest
                coroutineScope {
                    launch{
                        SettingsRepository(app).settings.collect{s->db.withTransaction{
                            val old=dao.link()?.takeIf{it.enabled&&it.epoch==epoch}?:return@withTransaction
                            val current=JsonConfig.apply(old,s)
                            if(current!=old)dao.link(current)
                        }}
                    }
                    val periodic=PeriodicWorkRequestBuilder<SheetsWorker>(15,TimeUnit.MINUTES)
                        .setInputData(workDataOf("epoch" to epoch)).setConstraints(constraints).addTag(tag).build()
                    work.enqueueUniquePeriodicWork("$tag-scan",ExistingPeriodicWorkPolicy.UPDATE,periodic)
                    dao.pendingVersions().distinctUntilChanged().collectLatest{n->
                        if(n>0){delay(200);wake(epoch)}
                    }
                }
            }
        }
    }
    fun wake(epoch:String){
        val job=OneTimeWorkRequestBuilder<SheetsWorker>().addTag(tag).setInputData(workDataOf("epoch" to epoch))
            .setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,60,TimeUnit.SECONDS).build()
        work.enqueueUniqueWork("$tag-$epoch",ExistingWorkPolicy.KEEP,job)
    }
    fun ticket()=generation
    suspend fun connect(account:ServiceAccount,target:String,ticket:Long)=withContext(Dispatchers.IO){
        checkTarget(target)
        val db=app.database
        val job=currentCoroutineContext().job
        fun active()=job.isActive&&valid(db,ticket)
        app.writeStore.flushAll()
        transfer.withLock{
            check(active())
            val old=db.dao().link()
            check(old==null||old.pausedForAuth)
            val id=UUID.randomUUID().toString()
            val api=SheetsApi.authorized(account,::active)
            gate.withLock{
                check(active())
                // Prove that encrypted storage is usable before attempting any sheet writes.
                try{vault.save(id,account)}catch(e:VaultFailure){
                    runCatching{vault.retain(old?.credentialId)}
                    throw e
                }
            }
            try{
                Publisher(api).initialize(checkEditor=true)
                gate.withLock{
                    check(active())
                    val config=SettingsRepository(app).settings.first()
                    db.withTransaction{
                        val previous=db.dao().link()
                        check(previous?.epoch==old?.epoch)
                        db.dao().link(JsonConfig.apply(SheetsLink(target=Publication.target,epoch=serviceEpoch(id),
                            lastSuccess=previous?.lastSuccess),config))
                    }
                    generation++
                    startWatching()
                }
            }finally{
                withContext(NonCancellable){
                    gate.withLock{
                        if(app.database===db && db.isOpen){
                            val current=db.dao().link()?.credentialId
                            runCatching{vault.retain(current)}
                        }
                    }
                }
            }
        }
    }
    suspend fun stop(forget:Boolean=false)=gate.withLock{
        generation++
        SheetsApi.cancel()
        work.cancelAllWorkByTag(tag)
        monitoring?.cancelAndJoin()
        monitoring=null
        val db=app.database
        db.withTransaction{
            val dao=db.dao()
            if(forget){dao.forgetVersions();dao.forgetLink()}
            else dao.link()?.let{dao.sealVersions();dao.link(it.renew().copy(enabled=false))}
        }
        if(forget)withContext(NonCancellable){vault.retain(null)}
    }
    suspend fun resume()=gate.withLock{
        val dao=app.database.dao()
        val link=dao.link()?:return@withLock
        val id=link.credentialId?:return@withLock
        if(!link.pausedForAuth&&!link.enabled){
            try{vault.read(id)}catch(e:VaultFailure){
                dao.link(link.copy(enabled=false,pausedForAuth=true,problem=connectionFailure(e)))
                throw e
            }
            dao.link(link.renew().copy(enabled=true,problem=""))
            startWatching()
        }
    }
    suspend fun backfill(start:Long,end:Long):Int{
        val db=app.database
        val gen=generation
        val dao=db.dao()
        var count=0
        app.writeStore.flushAll()
        for(day in dao.recordedDays().filter{it in start..end}){
            db.withTransaction{
                check(valid(db,gen)&&dao.link()?.let{it.enabled&&!it.pausedForAuth&&it.credentialId!=null}==true)
                if(dao.stage(day,"手动补传"))count++
            }
        }
        return count
    }
    suspend fun run(epoch:String):ListenableWorker.Result=transfer.withLock{
        val db=app.database
        val gen=generation
        val dao=db.dao()
        val job=currentCoroutineContext().job
        fun active()=job.isActive&&valid(db,gen)
        val result=ListenableWorker.Result.success()
        suspend fun current()=dao.link()?.takeIf{active()&&it.epoch==epoch&&it.enabled&&!it.pausedForAuth&&it.credentialId!=null}
        if(!active())return@withLock result
        val id=current()?.credentialId?:return@withLock result
        if(dao.pendingVersion()==null)return@withLock result
        try{
            val publisher=Publisher(SheetsApi.authorized(vault.read(id),::active))
            publisher.initialize()
            val start=android.os.SystemClock.elapsedRealtime()
            while(active()){
                val version=db.withTransaction{
                    if(current()==null)return@withTransaction null
                    val row=dao.pendingVersion()?:return@withTransaction null
                    if(row.due-System.currentTimeMillis() in 1L..3000L)return@withTransaction row
                    row.copy(started=true,mergeKey="").also{dao.updateVersion(it)}
                }?:break
                if(!version.started){delay((version.due-System.currentTimeMillis()).coerceIn(10,3000));continue}
                publisher.publish(version)
                db.withTransaction{
                    current()?.let{link->
                        val now=System.currentTimeMillis()
                        dao.updateVersion(version.copy(sent=now,payload=""))
                        dao.link(link.copy(problem="",lastSuccess=now))
                    }
                }
                if(android.os.SystemClock.elapsedRealtime()-start>360000&&dao.pendingVersion()!=null)return@withLock ListenableWorker.Result.retry()
            }
            result
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(!active())return@withLock result
            val status=(e as? HttpProblem)?.status
            val auth=status in setOf(401,403,404)||e is VaultFailure||e is TokenFailure && e.status in setOf(400,401,403)
            val permanent=auth||status==400||e is IllegalStateException||e is IllegalArgumentException
            val problem=when{
                auth->connectionFailure(e)
                status==429->"Google 限流，稍后重试"
                permanent->"表头、权限或回读异常，请核对专页后重试"
                else->"连接中断，等待自动重试"
            }
            db.withTransaction{current()?.let{dao.link(it.copy(problem=problem,pausedForAuth=auth))}}
            if(permanent)result else ListenableWorker.Result.retry()
        }
    }
}
class SheetsWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork()=withContext(Dispatchers.IO){
        val app=applicationContext as FitLogApplication
        try{
            if(app.seedState.first{it !is SeedState.Loading} !is SeedState.Ready)Result.retry()
            else app.sheets.run(inputData.getString("epoch").orEmpty())
        }catch(e:CancellationException){throw e}
        catch(_:Exception){Result.retry()}
    }
}
