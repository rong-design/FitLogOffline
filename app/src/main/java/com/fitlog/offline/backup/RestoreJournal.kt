package com.fitlog.offline.backup

import android.content.Context
import com.fitlog.offline.data.DatabaseSnapshots
import com.fitlog.offline.data.FitLogDatabase
import com.fitlog.offline.settings.SettingsRepository
import java.io.File
import java.io.FileOutputStream

/** A durable marker is published only after rollback files are complete. Any interrupted
 * restore rolls back before Room is opened on the next process launch. */
class RestoreJournal(private val context:Context,private val settings:SettingsRepository,private val databaseName:String) {
    init{require(databaseName==File(databaseName).name&&databaseName.isNotBlank())}
    private val root=File(context.filesDir,"restore-journals/$databaseName")
    private val pending=File(root,"pending")
    suspend fun prepare(db:FitLogDatabase){
        check(!pending.exists()){"有待恢复的回滚副本，请重新启动应用"}
        root.deleteRecursively();check(root.mkdirs())
        DatabaseSnapshots.create(db,File(root,"rollback.db"),includeDeviceState=true)
        File(root,"settings.json").writeBytes(settings.snapshot())
        copy(File(context.filesDir,"progress_photos"),File(root,"photos"))
        root.walkTopDown().filter{it.isFile}.forEach{FileOutputStream(it,true).use{out->out.fd.sync()}}
        val temp=File(root,"pending.tmp");FileOutputStream(temp).use{it.write(databaseName.toByteArray());it.fd.sync()}
        check(temp.renameTo(pending)){"无法写入恢复标记"}
    }
    suspend fun recover():Boolean {
        if(!pending.isFile)return false
        check(File(root,"rollback.db").isFile&&File(root,"settings.json").isFile){"回滚副本不完整"}
        val target=context.getDatabasePath(databaseName);target.parentFile?.mkdirs()
        listOf("-wal","-shm","-journal").forEach{File(target.path+it).delete()}
        File(root,"rollback.db").copyTo(target,true)
        FileOutputStream(target,true).use{it.fd.sync()}
        settings.restoreSnapshot(File(root,"settings.json").readBytes())
        val photos=File(context.filesDir,"progress_photos");photos.deleteRecursively();photos.mkdirs();copy(File(root,"photos"),photos)
        commit();return true
    }
    fun commit(){check(!pending.exists()||pending.delete()){"无法清除恢复标记"};root.deleteRecursively()}
    private fun copy(from:File,to:File){
        if(!from.exists())return
        from.walkTopDown().filter{it.isFile}.forEach{file->val target=File(to,file.relativeTo(from).path);target.parentFile?.mkdirs();file.copyTo(target,true)}
    }
    companion object {
        suspend fun recoverAll(context:Context,settings:SettingsRepository){
            File(context.filesDir,"restore-journals").listFiles()?.filter{it.isDirectory}?.forEach{if(File(it,"pending").isFile)RestoreJournal(context,settings,it.name).recover()else it.deleteRecursively()}
        }
    }
}
