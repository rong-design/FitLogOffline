package com.fitlog.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.backup.RestoreJournal
import com.fitlog.offline.data.*
import com.fitlog.offline.export.StreamingExportManager
import com.fitlog.offline.settings.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class RestoreJournalTest {
    @Test fun interruptedRestoreRecoversBeforeReopeningRoom()=runTest {
        val context=ApplicationProvider.getApplicationContext<Context>();val name="journal-${System.nanoTime()}.db"
        val settings=SettingsRepository(context);settings.update(UserSettings(skin="运动仪表盘"))
        var db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build()
        db.dao().upsertBody(BodyRecordEntity(dateEpochDay=10,weightKg=80.0))
        db.dao().upsertBody(BodyRecordEntity(id=100,dateEpochDay=20,weightKg=80.0));db.dao().deleteBodyDay(20)
        val journal=RestoreJournal(context,settings,name);journal.prepare(db);db.close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path,null,SQLiteDatabase.OPEN_READWRITE).use{it.execSQL("DELETE FROM body_records")}
        settings.update(UserSettings(skin="轻盈生活记录"))
        RestoreJournal.recoverAll(context,settings)
        db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build()
        assertEquals(80.0,db.dao().bodyOnce(10)!!.weightKg,0.0);assertEquals("运动仪表盘",settings.settings.first().skin)
        assertFalse(File(context.filesDir,"restore-journals/$name/pending").exists())
        db.dao().upsertBody(BodyRecordEntity(dateEpochDay=11,weightKg=81.0));assertTrue(db.dao().bodyOnce(11)!!.id>100)
        db.close();context.deleteDatabase(name)
    }
    @Test fun streamingExportIncludesRuntimeAndEverySetField()=runTest {
        val context=ApplicationProvider.getApplicationContext<Context>();val db=Room.inMemoryDatabaseBuilder(context,FitLogDatabase::class.java).allowMainThreadQueries().build()
        db.dao().upsertBody(BodyRecordEntity(dateEpochDay=10,weightKg=80.0))
        val output=ByteArrayOutputStream();StreamingExportManager(context,db).write(10,10,output)
        var count=0;var body="";var groups=""
        ZipInputStream(output.toByteArray().inputStream()).use{zip->while(true){val entry=zip.nextEntry?:break;if(entry.name.startsWith("xl/worksheets/sheet"))count++;if(entry.name=="xl/worksheets/sheet8.xml")body=zip.readBytes().decodeToString();if(entry.name=="xl/worksheets/sheet6.xml")groups=zip.readBytes().decodeToString()}}
        assertEquals(21,count);assertTrue(body.contains("1970-01-11"));assertTrue(body.contains("<v>80.0</v>"));assertTrue(groups.contains("完成时单调时钟毫秒"));db.close()
    }
}
