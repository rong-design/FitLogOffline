package com.fitlog.offline.backup

import android.annotation.SuppressLint
import androidx.room.withTransaction
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.storage.StorageManager
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fitlog.offline.BuildConfig
import com.fitlog.offline.data.FitLogDatabase
import com.fitlog.offline.data.DatabaseSnapshots
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.fitlog.offline.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupInfo(
    val formatVersion: Int,
    val schemaVersion: Int,
    val createdAt: Long,
    val files: Int,
    val sha256: String,
    val workouts: Int = 0,
    val foodEntries: Int = 0,
    val bodyRecords: Int = 0,
    val includesPhotos: Boolean = false,
    val recordCounts: Map<String, Int> = emptyMap(),
    val repairedTrainingTemplates:Int=0,
    val repairedMealTemplates:Int=0
)

class BackupManager(
    private val context: Context,
    private val db: FitLogDatabase,
    private val settings: SettingsRepository,
    private val databaseName: String = "fitlog.db"
) {
    companion object {
        private val operation=Mutex()
        const val CURRENT_FORMAT_VERSION = 3
        const val CURRENT_SCHEMA_VERSION = 9

        val DATA_TABLES = listOf(
            "exercises",
            "foods",
            "workouts",
            "workout_exercises",
            "training_sets",
            "training_set_rounds",
            "food_entries",
            "body_records",
            "recovery_records",
            "training_templates",
            "training_template_exercises",
            "meal_templates",
            "meal_template_items",
            "progress_photos",
            "lookup_options",
            "daily_training_summaries",
            "daily_nutrition_summaries",
            "seed_markers",
            "workout_runtime_state"
        )
    }

    suspend fun create(uri: Uri): BackupInfo = withContext(Dispatchers.IO) { operation.withLock {
        val temp=File(context.cacheDir,"backup-${java.util.UUID.randomUUID()}.partial")
        try {
            temp.outputStream().use{writeBackup(it)}
            val info=temp.inputStream().use{verifyStream(it)}
            context.contentResolver.openOutputStream(uri,"w")!!.use{out->temp.inputStream().use{it.copyTo(out)}}
            context.contentResolver.openInputStream(uri)!!.use{verifyStream(it)}
            info
        }finally{temp.delete()}
    }}

    suspend fun create(file: File): BackupInfo = withContext(Dispatchers.IO) { operation.withLock {
        file.parentFile?.mkdirs();require(!file.exists()){"备份文件已存在"}
        val temp=File(file.parentFile,"${file.name}.${java.util.UUID.randomUUID()}.partial")
        try {
            temp.outputStream().use{writeBackup(it)}
            val info=temp.inputStream().use{verifyStream(it)}
            java.io.FileOutputStream(temp,true).use{it.fd.sync()}
            check(temp.renameTo(file)){"备份转正失败"}
            info
        }finally{temp.delete()}
    }}

    suspend fun verify(uri: Uri): BackupInfo = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)!!.use { verifyStream(it) }
    }

    suspend fun verify(file: File): BackupInfo = withContext(Dispatchers.IO) {
        file.inputStream().use { verifyStream(it) }
    }

    private suspend fun writeBackup(output: OutputStream): BackupInfo {
        val stage=createStage("snapshot")
        try {
            val snapshot=File(stage,"database/fitlog.db")
            val capture=settings.coordinateSnapshot {db.withTransaction {
            DatabaseSnapshots.create(db,snapshot)
            val payload=linkedMapOf("database/fitlog.db" to snapshot)
            val preferences=File(stage,"preferences/settings.json").apply{parentFile!!.mkdirs();writeBytes(settings.snapshot())}
            payload["preferences/settings.json"]=preferences
            val recordCounts:Map<String,Int>
            SQLiteDatabase.openDatabase(snapshot.path,null,SQLiteDatabase.OPEN_READONLY).use{sqlite->
                require(userVersion(sqlite)==CURRENT_SCHEMA_VERSION){"当前数据库版本异常"}
                recordCounts=DATA_TABLES.associateWith{count(sqlite,it)}
                sqlite.rawQuery("SELECT localPath FROM progress_photos",null).use{cursor->while(cursor.moveToNext()){
                    val photo=File(cursor.getString(0));require(photo.isFile){"进度照片文件缺失：${photo.name}"}
                    val name="media/progress_photos/${photo.name}"
                    require(name !in payload){"进度照片文件名重复：${photo.name}"}
                    val copy=File(stage,name);copy.parentFile!!.mkdirs();photo.copyTo(copy)
                    payload[name]=copy
                }}
            }
                payload to recordCounts
            }}
            val (payload,recordCounts)=capture
            val now=System.currentTimeMillis();val checks=payload.mapValues{sha(it.value)}
            val includesPhotos=recordCounts.getValue("progress_photos")>0
            val manifest=JSONObject().put("formatVersion",CURRENT_FORMAT_VERSION).put("databaseSchemaVersion",CURRENT_SCHEMA_VERSION)
                .put("appVersion",BuildConfig.VERSION_NAME).put("createdAt",now).put("platform","Android")
                .put("fileCount",payload.size).put("includesPhotos",includesPhotos).put("checksumAlgorithm","SHA-256")
                .put("recordCounts",JSONObject().apply{recordCounts.forEach{(key,value)->put(key,value)}})
            ZipOutputStream(BufferedOutputStream(output)).use{zip->
                fun text(name:String,value:String){zip.putNextEntry(ZipEntry(name));zip.write(value.toByteArray());zip.closeEntry()}
                text("manifest.json",manifest.toString(2))
                payload.forEach{(name,file)->zip.putNextEntry(ZipEntry(name));file.inputStream().use{it.copyTo(zip)};zip.closeEntry()}
                text("checksums.sha256",checks.entries.joinToString("\n",postfix="\n"){"${it.value}  ${it.key}"})
                text("README.txt","训练·饮食本地备份 v3。包含一致性数据库快照、设置与照片；兼容读取 v1/v2。")
            }
            return backupInfo(CURRENT_FORMAT_VERSION,CURRENT_SCHEMA_VERSION,now,payload.size,checks.getValue("database/fitlog.db"),includesPhotos,recordCounts)
        }finally{stage.deleteRecursively()}
    }

    private fun verifyStream(input: InputStream): BackupInfo {
        val stage = createStage("verify")
        return try {
            extract(input, stage)
            validateStage(stage)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun extract(input: InputStream, stage: File) {
        val seen=mutableSetOf<String>()
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = File(stage, entry.name).canonicalFile
                require(target.path.startsWith(stage.canonicalPath + File.separator)) {
                    "非法备份路径"
                }
                require(seen.add(target.path)){"备份包含重复路径"}
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    private fun validateStage(stage: File): BackupInfo {
        val manifestFile = File(stage, "manifest.json")
        val checksFile = File(stage, "checksums.sha256")
        require(manifestFile.isFile && checksFile.isFile) { "备份缺少清单或校验和" }
        val manifest = JSONObject(manifestFile.readText())
        val formatVersion = manifest.getInt("formatVersion")
        require(formatVersion in 1..CURRENT_FORMAT_VERSION) {
            "不支持的备份格式：$formatVersion"
        }
        require(manifest.optString("checksumAlgorithm", "SHA-256") == "SHA-256") {
            "不支持的校验算法"
        }

        val checkedFiles = linkedMapOf<String, String>()
        checksFile.readLines().filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split("  ", limit = 2)
            require(parts.size == 2) { "校验和清单格式错误" }
            val file = File(stage, parts[1]).canonicalFile
            require(file.isFile && file.path.startsWith(stage.canonicalPath + File.separator)) {
                "备份数据文件缺失：${parts[1]}"
            }
            require(sha(file) == parts[0]) { "校验失败：${parts[1]}" }
            checkedFiles[parts[1]] = parts[0]
        }
        require(checkedFiles.size == manifest.getInt("fileCount")) { "备份数据文件数量不一致" }
        require(checkedFiles.containsKey("database/fitlog.db")) { "备份缺少数据库" }
        if (formatVersion >= 2) {
            require(checkedFiles.containsKey("preferences/settings.json")) { "备份缺少设置" }
        }

        val dbFile = File(stage, "database/fitlog.db")
        val sqlite = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        val actualSchema: Int
        val actualCounts: Map<String, Int>
        try {
            sqlite.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                require(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                    "数据库完整性检查失败"
                }
            }

            actualSchema = userVersion(sqlite)
            require(actualSchema in 1..CURRENT_SCHEMA_VERSION) {
                "不支持的数据库版本：$actualSchema"
            }
            actualCounts = DATA_TABLES.associateWith { table ->
                if (tableExists(sqlite, table)) count(sqlite, table) else 0
            }
        } finally {
            sqlite.close()
        }

        val declaredSchema = manifest.getInt("databaseSchemaVersion")
        if (formatVersion >= 2) {
            require(declaredSchema == actualSchema) { "数据库版本与备份清单不一致" }
            val declaredCounts = manifest.getJSONObject("recordCounts")
            DATA_TABLES.filter { formatVersion >= 3 || it !in setOf("seed_markers","workout_runtime_state") }.forEach { table ->
                require(declaredCounts.has(table)) { "备份清单缺少表：$table" }
                require(declaredCounts.getInt(table) == actualCounts.getValue(table)) {
                    "记录数校验失败：$table"
                }
            }
            val expectedPhotos = actualCounts.getValue("progress_photos")
            val archivedPhotos = checkedFiles.keys.count { it.startsWith("media/progress_photos/") }
            require(archivedPhotos == expectedPhotos) { "进度照片文件与数据库记录不一致" }
        }

        val repairs=SQLiteDatabase.openDatabase(dbFile.path,null,SQLiteDatabase.OPEN_READWRITE).use{sql->
            val missing=linkedMapOf("training_templates" to linkedSetOf<Long>(),"meal_templates" to linkedSetOf<Long>())
            sql.rawQuery("PRAGMA foreign_key_check",null).use{cursor->while(cursor.moveToNext()){
                val child=cursor.getString(0);val rowId=cursor.getLong(1);val parent=cursor.getString(2)
                require(actualSchema<=7 && ((child=="training_template_exercises"&&parent=="training_templates")||(child=="meal_template_items"&&parent=="meal_templates"))){"数据库关联完整性检查失败：$child #$rowId → $parent"}
                sql.rawQuery("SELECT templateId FROM $child WHERE rowid=?",arrayOf(rowId.toString())).use{r->check(r.moveToFirst());missing.getValue(parent).add(r.getLong(0))}
            }}
            sql.beginTransaction()
            try{
                missing.forEach{(table,ids)->ids.forEach{id->
                    val training=table=="training_templates"
                    val values=android.content.ContentValues().apply{put("id",id);put("name",(if(training)"恢复的训练模板" else "恢复的饮食模板")+" #$id");put("payload","");put("notes","旧版备份中父记录缺失，已保留明细并标记删除");put("builtIn",0);put("deleted",1);if(training)put("bodyParts","")}
                    sql.insertOrThrow(table,null,values)
                }}
                sql.rawQuery("PRAGMA foreign_key_check",null).use{check(!it.moveToFirst()){"修复后关联检查失败"}}
                sql.setTransactionSuccessful()
            }finally{sql.endTransaction()}
            missing.getValue("training_templates").size to missing.getValue("meal_templates").size
        }
        val effectiveCounts = if (formatVersion >= 2) actualCounts else {
            val legacy = manifest.optJSONObject("recordCounts") ?: JSONObject()
            actualCounts + mapOf(
                "workouts" to legacy.optInt("workouts", actualCounts["workouts"] ?: 0),
                "food_entries" to legacy.optInt("foodEntries", actualCounts["food_entries"] ?: 0),
                "body_records" to legacy.optInt("bodyRecords", actualCounts["body_records"] ?: 0)
            )
        }
        return backupInfo(
            formatVersion,
            actualSchema,
            manifest.getLong("createdAt"),
            manifest.getInt("fileCount"),
            sha(dbFile),
            manifest.optBoolean("includesPhotos"),
            effectiveCounts
        ).copy(repairedTrainingTemplates=repairs.first,repairedMealTemplates=repairs.second)
    }

    suspend fun restore(uri: Uri): BackupInfo = withContext(Dispatchers.IO) {
        operation.withLock{context.contentResolver.openInputStream(uri)!!.use { restoreStream(it) }}
    }

    suspend fun restore(file: File): BackupInfo = withContext(Dispatchers.IO) {
        operation.withLock{file.inputStream().use { restoreStream(it) }}
    }

    private suspend fun restoreStream(input: InputStream): BackupInfo {
        val stage = createStage("restore")
        val journal=RestoreJournal(context,settings,databaseName)
        return try {
            extract(input,stage)
            val info=validateStage(stage)
            val stagedDb=File(stage,"database/fitlog.db")
            require(availableBytes()>stagedDb.length()*3){"可用存储空间不足"}
            val candidateName="restore-validated-${java.util.UUID.randomUUID()}.db"
            val candidate=context.getDatabasePath(candidateName)
            stagedDb.copyTo(candidate,true)
            try {
                val migrated=androidx.room.Room.databaseBuilder(context,FitLogDatabase::class.java,candidateName)
                    .addMigrations(com.fitlog.offline.data.Migrations.MIGRATION_1_2,com.fitlog.offline.data.Migrations.MIGRATION_2_3,com.fitlog.offline.data.Migrations.MIGRATION_3_4,com.fitlog.offline.data.Migrations.MIGRATION_4_5,com.fitlog.offline.data.Migrations.MIGRATION_5_6,com.fitlog.offline.data.Migrations.MIGRATION_6_7,com.fitlog.offline.data.Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9)
                    .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE).build()
                try{
                    // Untrusted archives must never arm a local network connection.
                    migrated.openHelper.writableDatabase.execSQL("DELETE FROM sheets_link")
                    migrated.openHelper.writableDatabase.execSQL("DELETE FROM sheets_versions")
                    migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use{check(!it.moveToFirst()){"恢复后的关联检查失败"}}}finally{migrated.close()}
                candidate.copyTo(stagedDb,true)
            }finally{context.deleteDatabase(candidateName)}
            journal.prepare(db)
            val target=context.getDatabasePath(databaseName)
            db.close()
            try {
                deleteSidecars(target);stagedDb.copyTo(target,true);relocatePhotoPaths(target)
                File(stage,"preferences/settings.json").takeIf{it.isFile}?.let{settings.restoreSnapshot(it.readBytes())}
                replaceDirectory(File(stage,"media/progress_photos"),File(context.filesDir,"progress_photos"))
                java.io.FileOutputStream(target,true).use{it.fd.sync()}
                journal.commit()
                info
            }catch(error:Throwable){
                try{journal.recover()}catch(rollback:Throwable){error.addSuppressed(rollback)}
                throw error
            }
        }finally{stage.deleteRecursively()}
    }

    private fun backupInfo(
        formatVersion: Int,
        schemaVersion: Int,
        createdAt: Long,
        files: Int,
        databaseSha: String,
        includesPhotos: Boolean,
        counts: Map<String, Int>
    ) = BackupInfo(
        formatVersion = formatVersion,
        schemaVersion = schemaVersion,
        createdAt = createdAt,
        files = files,
        sha256 = databaseSha,
        workouts = counts["workouts"] ?: 0,
        foodEntries = counts["food_entries"] ?: 0,
        bodyRecords = counts["body_records"] ?: 0,
        includesPhotos = includesPhotos,
        recordCounts = counts
    )

    private fun userVersion(database: SupportSQLiteDatabase): Int =
        database.query("PRAGMA user_version").use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun userVersion(database: SQLiteDatabase): Int =
        database.rawQuery("PRAGMA user_version", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun count(database: SupportSQLiteDatabase, table: String): Int =
        database.query("SELECT COUNT(*) FROM `$table`").use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun count(database: SQLiteDatabase, table: String): Int =
        database.rawQuery("SELECT COUNT(*) FROM `$table`", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    private fun tableExists(database: SQLiteDatabase, table: String): Boolean =
        database.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { it.moveToFirst() }

    private fun deleteSidecars(databaseFile: File) {
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            File(databaseFile.path + suffix).takeIf { it.exists() }?.delete()
        }
    }

    private fun relocatePhotoPaths(databaseFile: File) {
        val sqlite = SQLiteDatabase.openDatabase(
            databaseFile.path,
            null,
            SQLiteDatabase.OPEN_READWRITE
        )
        try {
            if (tableExists(sqlite, "progress_photos")) {
                val rows = mutableListOf<Pair<Long, String>>()
                sqlite.rawQuery("SELECT id, localPath FROM progress_photos", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        rows += cursor.getLong(0) to cursor.getString(1)
                    }
                }
                rows.forEach { (id, oldPath) ->
                    val destination = File(
                        context.filesDir,
                        "progress_photos/${File(oldPath).name}"
                    ).path
                    sqlite.execSQL(
                        "UPDATE progress_photos SET localPath=? WHERE id=?",
                        arrayOf(destination, id)
                    )
                }
            }
            if (tableExists(sqlite, "body_records")) {
                val rows = mutableListOf<Pair<Long, String>>()
                sqlite.rawQuery(
                    "SELECT id, photoPath FROM body_records WHERE photoPath IS NOT NULL",
                    null
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        rows += cursor.getLong(0) to cursor.getString(1)
                    }
                }
                rows.forEach { (id, oldPath) ->
                    val destination = File(
                        context.filesDir,
                        "progress_photos/${File(oldPath).name}"
                    ).path
                    sqlite.execSQL(
                        "UPDATE body_records SET photoPath=? WHERE id=?",
                        arrayOf(destination, id)
                    )
                }
            }
        } finally {
            sqlite.close()
        }
    }

    private fun createStage(prefix: String) =
        File(context.cacheDir, "$prefix-${java.util.UUID.randomUUID()}")
            .apply { mkdirs() }

    private fun copyDirectory(source: File, target: File) {
        if (!source.exists()) return
        source.walkTopDown().filter { it.isFile }.forEach { file ->
            val out = File(target, file.relativeTo(source).path)
            out.parentFile?.mkdirs()
            file.copyTo(out, true)
        }
    }

    private fun replaceDirectory(source: File, target: File) {
        if (target.exists()) target.deleteRecursively()
        target.mkdirs()
        copyDirectory(source, target)
    }

    @SuppressLint("UsableSpace")
    private fun availableBytes(): Long =
        runCatching {
            context.getSystemService(StorageManager::class.java)
                .getAllocatableBytes(StorageManager.UUID_DEFAULT)
        }.getOrNull()?.takeIf { it > 0 } ?: context.filesDir.usableSpace

    private fun sha(file:File):String {
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use{input->val buffer=ByteArray(65536);while(true){val read=input.read(buffer);if(read<0)break;digest.update(buffer,0,read)}}
        return digest.digest().joinToString(""){"%02x".format(it)}
    }
}
