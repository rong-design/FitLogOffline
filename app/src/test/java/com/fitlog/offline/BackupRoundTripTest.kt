package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.backup.BackupManager
import com.fitlog.offline.data.*
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BackupRoundTripTest {
 @Test fun completeBackupRestoreRoundTrip()=runTest{
    val context=ApplicationProvider.getApplicationContext<Context>();val name="roundtrip-${System.nanoTime()}.db";var db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).addMigrations(Migrations.MIGRATION_1_2,Migrations.MIGRATION_2_3,Migrations.MIGRATION_3_4,Migrations.MIGRATION_4_5,Migrations.MIGRATION_5_6,Migrations.MIGRATION_6_7,Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9).allowMainThreadQueries().build();val dao=db.dao();val settings=SettingsRepository(context);settings.update(UserSettings(theme="浅色",weightUnit="lb",summaryIncludeGroupTime=true,trainingKeepScreenOn=false,trainingLockScreenEnabled=true));val ex=ExerciseEntity(id="custom",name="自定义动作",primaryMuscle="背",equipment="哑铃",movementPattern="水平拉",builtIn=false,userCreated=true);dao.insertExercise(ex);val repo=FitLogRepository(db);val w=repo.startWorkout(day=10);val we=repo.addExercise(w,ex.id);repo.addSet(we);val food=FoodIngredientEntity(id="customFood",name="自定义食材",category="谷物",kcal100=100.0,protein100=10.0,carbs100=10.0,fat100=1.0,fiber100=1.0,source="用户",builtIn=false,userCreated=true);dao.insertFood(food);dao.link(SheetsLink(target="test-only",epoch="private"));repo.addFood(10,"早餐",food,100.0);dao.upsertBody(BodyRecordEntity(dateEpochDay=10,weightKg=80.0));dao.upsertRecovery(RecoveryRecordEntity(dateEpochDay=10,sleepHours=8.0));val media=File(context.filesDir,"progress_photos/test-roundtrip.jpg").apply{parentFile!!.mkdirs();writeBytes(byteArrayOf(1,2,3,4))};dao.insertPhoto(ProgressPhotoEntity(dateEpochDay=10,localPath=media.path));val archive=File(context.cacheDir,"roundtrip.fitbackup");val manager=BackupManager(context,db,settings,name);assertNotNull(dao.pendingVersion());val created=manager.create(archive);assertTrue(created.includesPhotos);assertEquals(BackupManager.CURRENT_FORMAT_VERSION,created.formatVersion);assertEquals(BackupManager.CURRENT_SCHEMA_VERSION,created.schemaVersion);assertEquals(BackupManager.DATA_TABLES.toSet(),created.recordCounts.keys);assertEquals(1,created.recordCounts["recovery_records"]);assertEquals(1,created.workouts);dao.clearWorkouts();dao.clearFoodEntries();settings.update(UserSettings(theme="深色"));media.writeBytes(byteArrayOf(9));val restored=manager.restore(archive);assertEquals(created.sha256,restored.sha256)
    db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).addMigrations(Migrations.MIGRATION_1_2,Migrations.MIGRATION_2_3,Migrations.MIGRATION_3_4,Migrations.MIGRATION_4_5,Migrations.MIGRATION_5_6,Migrations.MIGRATION_6_7,Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9).allowMainThreadQueries().build();assertNull(db.dao().link());assertNull(db.dao().pendingVersion());assertEquals(1,db.dao().workoutCount());assertEquals(1,db.dao().foodEntryCount());assertEquals(1,db.dao().bodyCount());assertEquals(1,db.dao().recoveryCount());assertEquals("浅色",settings.settings.first().theme);assertTrue(settings.settings.first().summaryIncludeGroupTime);assertFalse(settings.settings.first().trainingKeepScreenOn);assertTrue(settings.settings.first().trainingLockScreenEnabled);assertArrayEquals(byteArrayOf(1,2,3,4),media.readBytes());db.close();context.deleteDatabase(name);archive.delete();media.delete()
 }

 @Test fun corruptedBackupIsRejected()=runTest{val context=ApplicationProvider.getApplicationContext<Context>();val name="corrupt-${System.nanoTime()}.db";val db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build();val file=File(context.cacheDir,"bad.fitbackup").apply{writeText("not a zip")};val manager=BackupManager(context,db,SettingsRepository(context),name);runCatching{manager.verify(file)}.onSuccess{fail("损坏备份不应通过")};db.close();context.deleteDatabase(name);file.delete()}
}
