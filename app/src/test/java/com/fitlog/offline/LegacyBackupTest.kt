package com.fitlog.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.backup.BackupManager
import com.fitlog.offline.data.*
import com.fitlog.offline.settings.*
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class LegacyBackupTest {
    @Test fun v1AndV2Schema7ArchivesRestoreThroughRealMigration()=runTest {
        val context=ApplicationProvider.getApplicationContext<Context>();val settings=SettingsRepository(context)
        for(format in 1..2){
            val id=System.nanoTime();val legacy=File(context.cacheDir,"legacy-$id.db")
            val schema=JSONObject(javaClass.classLoader!!.getResourceAsStream("com.fitlog.offline.data.FitLogDatabase/7.json")!!.bufferedReader().readText()).getJSONObject("database")
            val counts=JSONObject()
            SQLiteDatabase.openOrCreateDatabase(legacy,null).use{sql->
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()){
                    val entity=entities.getJSONObject(i);val table=entity.getString("tableName")
                    sql.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}",table))
                    val indices=entity.getJSONArray("indices");for(j in 0 until indices.length())sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("${'$'}{TABLE_NAME}",table))
                }
                val setup=schema.getJSONArray("setupQueries");for(i in 0 until setup.length())sql.execSQL(setup.getString(i))
                sql.execSQL("INSERT INTO body_records(id,dateEpochDay,weightKg,notes) VALUES(1,10,80,'旧版记录')")
                sql.version=7
                BackupManager.DATA_TABLES.filter{it !in setOf("seed_markers","workout_runtime_state")}.forEach{table->counts.put(table,sql.rawQuery("SELECT COUNT(*) FROM $table",null).use{it.moveToFirst();it.getInt(0)})}
            }
            val archive=File(context.cacheDir,"legacy-$id.fitbackup")
            val payload=linkedMapOf("database/fitlog.db" to legacy.readBytes(),"preferences/settings.json" to settings.snapshot())
            val manifest=JSONObject().put("formatVersion",format).put("databaseSchemaVersion",7).put("fileCount",payload.size).put("createdAt",1000L).put("includesPhotos",false).put("recordCounts",counts)
            ZipOutputStream(archive.outputStream()).use{zip->
                fun add(name:String,bytes:ByteArray){zip.putNextEntry(ZipEntry(name));zip.write(bytes);zip.closeEntry()}
                add("manifest.json",manifest.toString().toByteArray());payload.forEach{(name,bytes)->add(name,bytes)}
                add("checksums.sha256",payload.entries.joinToString("\n"){(name,bytes)->MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}+"  "+name}.toByteArray())
            }
            val name="legacy-target-$id.db"
            var db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build()
            db.dao().upsertBody(BodyRecordEntity(dateEpochDay=10,weightKg=90.0))
            val manager=BackupManager(context,db,settings,name)
            assertEquals(format,manager.verify(archive).formatVersion);manager.restore(archive)
            db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build()
            assertEquals(80.0,db.dao().bodyOnce(10)!!.weightKg,0.0);assertEquals("旧版记录",db.dao().bodyOnce(10)!!.notes)
            assertEquals(9,db.openHelper.writableDatabase.version)
            db.close();context.deleteDatabase(name);legacy.delete();archive.delete()
        }
    }
}
