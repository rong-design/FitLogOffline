package com.fitlog.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.backup.BackupManager
import com.fitlog.offline.data.FitLogDatabase
import com.fitlog.offline.settings.SettingsRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class UserLegacyBackupTest {
    @Test fun actualUserArchivePreservesEveryOriginalRowAndRoundTrips()=runTest {
        val archive=File(System.getenv("FITLOG_LEGACY_BACKUP") ?: "local-test.fitbackup.zip")
        assumeTrue("用户私有附件仅在本机验证，不纳入源码分发",archive.isFile)
        val context=ApplicationProvider.getApplicationContext<Context>()
        val original=File(context.cacheDir,"user-original.db")
        ZipFile(archive).use{zip->zip.getInputStream(zip.getEntry("database/fitlog.db")).use{input->original.outputStream().use{input.copyTo(it)}}}
        val expected=linkedMapOf<String,Pair<List<String>,List<List<String?>>>>()
        SQLiteDatabase.openDatabase(original.path,null,SQLiteDatabase.OPEN_READONLY).use{sql->
            BackupManager.DATA_TABLES.forEach{table->
                if(sql.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name=?",arrayOf(table)).use{it.moveToFirst()}){
                    sql.rawQuery("SELECT * FROM $table ORDER BY rowid",null).use{c->
                        val columns=c.columnNames.toList();val rows=mutableListOf<List<String?>>()
                        while(c.moveToNext())rows.add(columns.indices.map{if(c.isNull(it))null else c.getString(it)})
                        expected[table]=columns to rows
                    }
                }
            }
        }
        val name="user-restore-${System.nanoTime()}.db"
        val settings=SettingsRepository(context)
        fun open()=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build()
        var db=open()
        try{
            val manager=BackupManager(context,db,settings,name)
            val info=manager.verify(archive)
            assertEquals(6,info.repairedTrainingTemplates);assertEquals(5,info.repairedMealTemplates)
            manager.restore(archive);db=open()
            fun assertOriginalRows(){
                val sql=db.openHelper.writableDatabase
                expected.forEach{(table,data)->
                    val (columns,rows)=data
                    val actual=mutableListOf<List<String?>>()
                    sql.query("SELECT ${columns.joinToString(",")} FROM $table ORDER BY rowid").use{c->while(c.moveToNext())actual.add(columns.indices.map{if(c.isNull(it))null else c.getString(it)})}
                    assertTrue("原始行被修改或丢失：$table",actual.containsAll(rows))
                    assertEquals("记录数：$table",rows.size+(if(table=="training_templates")6 else if(table=="meal_templates")5 else 0),actual.size)
                }
                sql.query("PRAGMA foreign_key_check").use{assertFalse(it.moveToFirst())}
                sql.query("SELECT COUNT(*) FROM training_templates WHERE id BETWEEN 1 AND 6 AND deleted=1").use{it.moveToFirst();assertEquals(6,it.getInt(0))}
            }
            assertOriginalRows()
            val roundtrip=File(context.cacheDir,"user-roundtrip-${System.nanoTime()}.fitbackup")
            val current=BackupManager(context,db,settings,name)
            current.create(roundtrip);current.restore(roundtrip);db=open();assertOriginalRows();roundtrip.delete()
        }finally{db.close();context.deleteDatabase(name);original.delete()}
    }
}
