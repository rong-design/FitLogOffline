package com.fitlog.offline.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.settings.SettingsRepository
import java.io.File

class AutoBackupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result=runCatching{
        val app=applicationContext as FitLogApplication
        val dir=File(app.filesDir,"backups").apply{mkdirs()}
        val file=File(dir,"fitlog_auto_${System.currentTimeMillis()}.fitbackup")
        BackupManager(app,app.database,SettingsRepository(app)).create(file)
        dir.listFiles()?.sortedByDescending{it.lastModified()}?.drop(inputData.getInt("retention",7).coerceIn(1,30))?.forEach{it.delete()}
        Result.success()
    }.getOrElse{Result.retry()}
}
