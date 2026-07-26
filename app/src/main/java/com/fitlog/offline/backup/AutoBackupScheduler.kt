package com.fitlog.offline.backup

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

object AutoBackupScheduler {
    private const val NAME="fitlog-local-auto-backup"
    fun update(context:Context,enabled:Boolean,frequency:String,retention:Int){val wm=WorkManager.getInstance(context);if(!enabled){wm.cancelUniqueWork(NAME);return};val days=if(frequency=="每周")7L else 1L;val request=PeriodicWorkRequestBuilder<AutoBackupWorker>(days,TimeUnit.DAYS).setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build()).setInputData(workDataOf("retention" to retention.coerceIn(1,30))).build();wm.enqueueUniquePeriodicWork(NAME,ExistingPeriodicWorkPolicy.UPDATE,request)}
}
