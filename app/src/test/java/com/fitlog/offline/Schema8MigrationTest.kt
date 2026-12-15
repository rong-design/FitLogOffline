package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.*
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],application=android.app.Application::class)
class Schema8MigrationTest {
    @Test fun version7MigratesHistoricalRowsWithoutRewritingSnapshotsOrTiming()=runTest {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="schema8-${System.nanoTime()}.db"
        val schema=JSONObject(javaClass.classLoader!!.getResourceAsStream("com.fitlog.offline.data.FitLogDatabase/7.json")!!.bufferedReader().readText()).getJSONObject("database")
        val callback=object:SupportSQLiteOpenHelper.Callback(7) {
            override fun onCreate(db:SupportSQLiteDatabase) {
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    db.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}",entity.getString("tableName")))
                    val indices=entity.getJSONArray("indices")
                    for(j in 0 until indices.length())db.execSQL(indices.getJSONObject(j).getString("createSql").replace("${'$'}{TABLE_NAME}",entity.getString("tableName")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length())db.execSQL(setup.getString(i))
            }
            override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int){}
        }
        val legacy=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())
        fun insert(db:SupportSQLiteDatabase,table:String,overrides:Map<String,Any?>) {
            val values=linkedMapOf<String,Any?>()
            db.query("PRAGMA table_info($table)").use{cursor->while(cursor.moveToNext()) {
                val column=cursor.getString(1);val type=cursor.getString(2)
                values[column]=if(cursor.getInt(3)==0)null else if(type=="TEXT")"" else 0
            }}
            values.putAll(overrides)
            db.execSQL("INSERT INTO $table (${values.keys.joinToString()}) VALUES (${values.keys.joinToString{ "?" }})",values.values.toTypedArray())
        }
        val old=legacy.writableDatabase
        insert(old,"workouts",mapOf("id" to 1,"dateEpochDay" to 10,"startedAt" to 1000,"completed" to 1,"endedAt" to 150_000))
        insert(old,"workout_exercises",mapOf("id" to 2,"workoutId" to 1,"exerciseId" to null,"orderIndex" to 0,"exerciseNameSnapshot" to "旧动作","muscleSnapshot" to "胸部","recordTypeSnapshot" to "重量×次数"))
        insert(old,"training_sets",mapOf("id" to 3,"workoutExerciseId" to 2,"setIndex" to 1,"setType" to "正式组","weightKg" to 20.0,"reps" to 8,"perSideWeight" to 1,"completed" to 1,"startedAt" to 80_000,"completedAt" to 100_000,"groupTimeSeconds" to 45))
        legacy.close()
        val migrated=Room.databaseBuilder(context,FitLogDatabase::class.java,name).addMigrations(Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9).allowMainThreadQueries().build()
        try {
            val row=migrated.dao().trainingSet(3)!!
            assertEquals(100_000L,row.completedAt);assertEquals(45,row.groupTimeSeconds)
            assertEquals(20.0,row.weightKg!!,0.0);assertTrue(row.perSideWeight)
            assertNull(row.completionElapsedMillis)
            val action=migrated.dao().workoutExercise(2)!!
            assertEquals("旧动作",action.exerciseNameSnapshot)
            assertEquals(true,action.perSideSnapshot)
            assertEquals(false,action.bodyweightSnapshot)
            assertNull(action.weightedSnapshot)
            assertNull(migrated.dao().runtimeOnce(1))
            migrated.dao().saveRuntime(WorkoutRuntimeEntity(1,selectedUnitKey="exercise-2",anchorSetId=3,anchorWallMillis=100_000))
            assertEquals("exercise-2",migrated.dao().runtimeOnce(1)!!.selectedUnitKey)
            migrated.dao().deleteWorkout(migrated.dao().workout(1)!!)
            assertNull(migrated.dao().runtimeOnce(1))
        }finally{migrated.close();context.deleteDatabase(name)}
    }
}
