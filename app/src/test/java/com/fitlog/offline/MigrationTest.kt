package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.FitLogDatabase
import com.fitlog.offline.data.Migrations
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class MigrationTest {
 @Test fun migrateFullSchemaFrom1To9AndRoomValidates(){
    val context=ApplicationProvider.getApplicationContext<Context>();val name="migration-${System.nanoTime()}.db";val resource=requireNotNull(javaClass.classLoader!!.getResourceAsStream("com.fitlog.offline.data.FitLogDatabase/1.json"));val schema=JSONObject(resource.bufferedReader().readText()).getJSONObject("database");val entities=schema.getJSONArray("entities");val setup=schema.getJSONArray("setupQueries")
    val config=SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object:SupportSQLiteOpenHelper.Callback(1){override fun onCreate(db:SupportSQLiteDatabase){for(i in 0 until entities.length())db.execSQL(entities.getJSONObject(i).getString("createSql").replace("${'$'}{TABLE_NAME}",entities.getJSONObject(i).getString("tableName")));for(i in 0 until setup.length())db.execSQL(setup.getString(i))};override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int){}}).build();FrameworkSQLiteOpenHelperFactory().create(config).also{it.writableDatabase;it.close()}
    val migrated=Room.databaseBuilder(context,FitLogDatabase::class.java,name).addMigrations(Migrations.MIGRATION_1_2,Migrations.MIGRATION_2_3,Migrations.MIGRATION_3_4,Migrations.MIGRATION_4_5,Migrations.MIGRATION_5_6,Migrations.MIGRATION_6_7,Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9).allowMainThreadQueries().build();migrated.openHelper.writableDatabase.query("SELECT name FROM sqlite_master WHERE type='table' AND name='lookup_options'").use{assertTrue(it.moveToFirst())};migrated.openHelper.writableDatabase.query("SELECT name FROM sqlite_master WHERE type='table' AND name='training_set_rounds'").use{assertTrue(it.moveToFirst())};migrated.openHelper.writableDatabase.query("PRAGMA table_info(training_sets)").use{cursor->val found=mutableSetOf<String>();while(cursor.moveToNext())found+=cursor.getString(cursor.getColumnIndexOrThrow("name"));assertTrue("completedAt" in found);assertTrue("startedAt" in found);assertTrue("groupTimeSeconds" in found)};migrated.openHelper.writableDatabase.query("PRAGMA table_info(workout_exercises)").use{cursor->var found=false;while(cursor.moveToNext())if(cursor.getString(cursor.getColumnIndexOrThrow("name"))=="supersetGroupId")found=true;assertTrue(found)};migrated.openHelper.writableDatabase.query("SELECT initialized FROM seed_markers WHERE `key`='training_templates'").use{assertTrue(it.moveToFirst()&&it.getInt(0)==1)};migrated.close();context.deleteDatabase(name)
 }
}
