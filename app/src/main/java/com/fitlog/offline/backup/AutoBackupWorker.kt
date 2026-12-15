package com.fitlog.offline.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.SeedState
import kotlinx.coroutines.flow.first
import java.io.File

class AutoBackupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result=runCatching{
        val app=applicationContext as FitLogApplication
        check(app.seedState.first{it !is SeedState.Loading} is SeedState.Ready){"离线数据库尚未就绪"}
        app.writeStore.flushAll()
        val dir=File(app.filesDir,"backups").apply{mkdirs()}
        val file=File(dir,"fitlog_auto_${System.currentTimeMillis()}.fitbackup")
        BackupManager(app,app.database,SettingsRepository(app)).create(file)
        dir.listFiles()?.filter{it.isFile&&it.name.startsWith("fitlog_auto_")&&it.extension=="fitbackup"}?.sortedByDescending{it.lastModified()}?.drop(inputData.getInt("retention",7).coerceIn(1,30))?.forEach{it.delete()}
        applicationContext.getSharedPreferences("backup_status",Context.MODE_PRIVATE).edit()
            .putLong("success",System.currentTimeMillis()).remove("failure").apply()
        Result.success()
    }.getOrElse{
        if(it is kotlinx.coroutines.CancellationException)throw it
        applicationContext.getSharedPreferences("backup_status",Context.MODE_PRIVATE).edit()
            .putLong("failure",System.currentTimeMillis()).apply()
        Result.retry()
    }
}
