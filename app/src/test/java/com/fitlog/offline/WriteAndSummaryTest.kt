package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],application=android.app.Application::class)
class WriteAndSummaryTest {
    private lateinit var db:FitLogDatabase
    private lateinit var repo:FitLogRepository
    @Before fun setup() {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FitLogDatabase::class.java)
            .allowMainThreadQueries().build()
        repo=FitLogRepository(db)
    }
    @After fun close() { db.close() }
    @Test fun partialBodyEditsMergeAndUndoRefusesToClobberNewChanges()=runTest {
        repo.patchBody(100,BodyPatch(mapOf(BodyMetric.WEIGHT to 75.0),notes="保留"))
        coroutineScope {
            launch{repo.patchBody(100,BodyPatch(mapOf(BodyMetric.FAT to 18.0)))}
            launch{repo.patchBody(100,BodyPatch(mapOf(BodyMetric.WAIST to 80.0)))}
        }
        val old=db.dao().bodyOnce(100)!!
        assertEquals(18.0,old.bodyFatPercent!!,0.0);assertEquals(80.0,old.waistCm!!,0.0)
        val change=repo.patchBody(100,BodyPatch(mapOf(BodyMetric.FAT to null)))
        assertEquals(old.id,change.after!!.id);assertEquals("保留",change.after.notes)
        repo.restoreBody(100,change.after,change.before)
        assertEquals(old,db.dao().bodyOnce(100))
        repo.patchBody(100,BodyPatch(notes="新的备注"))
        assertTrue(runCatching{repo.restoreBody(100,old,null)}.isFailure)
        assertEquals("新的备注",db.dao().bodyOnce(100)!!.notes)
    }
    @Test fun recoveryClearDeletesEmptyRecordAndCanRestore()=runTest {
        repo.patchRecovery(100,RecoveryPatch(mapOf(RecoveryMetric.SLEEP to 8.0)))
        val change=repo.patchRecovery(100,RecoveryPatch(mapOf(RecoveryMetric.SLEEP to null)))
        assertNull(db.dao().recoveryOnce(100))
        repo.restoreRecovery(100,change.after,change.before)
        assertEquals(8.0,db.dao().recoveryOnce(100)!!.sleepHours!!,0.0)
    }
    private suspend fun exercise():Long {
        db.dao().insertExercise(ExerciseEntity(id="bench",name="卧推",primaryMuscle="胸部",equipment="杠铃",movementPattern="推"))
        return repo.addExercise(repo.startWorkout(day=100),"bench")
    }
    @Test fun fieldEditsPreserveCompletionTimingAndExertion()=runTest {
        val we=exercise();val id=repo.addSet(we)
        repo.updateSet(db.dao().trainingSet(id)!!.copy(weightKg=40.0,reps=10,rir=2.0,rpe=8.0))
        repo.markSetCompleted(id,true,100_000)
        val before=db.dao().trainingSet(id)!!
        repo.updateSetWeight(id,42.5);repo.updateSetReps(id,8)
        val after=db.dao().trainingSet(id)!!
        assertEquals(42.5,after.weightKg!!,0.0);assertEquals(8,after.reps)
        assertEquals(before.completed,after.completed);assertEquals(before.completedAt,after.completedAt)
        assertEquals(before.groupTimeSeconds,after.groupTimeSeconds)
        assertEquals(2.0,after.rir!!,0.0);assertEquals(8.0,after.rpe!!,0.0)
    }
    @Test fun concurrentAdjustmentsAcrossRepositoriesDoNotLoseUpdates()=runTest {
        val id=repo.addSet(exercise());val other=FitLogRepository(db)
        coroutineScope { repeat(40){i->launch(Dispatchers.Default) {
            (if(i%2==0)repo else other).adjustSetWeight(id,0.5)
        }} }
        assertEquals(20.0,db.dao().trainingSet(id)!!.weightKg!!,0.0)
        assertNull(db.dao().trainingSet(id)!!.reps)
    }
    @Test fun lateralRepsAndFormalSetCountsAgreeAcrossAnalyticsAndSummary()=runTest {
        val we=exercise();val workout=db.dao().workoutExercise(we)!!.workoutId;val id=repo.addSet(we)
        repo.updateSet(db.dao().trainingSet(id)!!.copy(weightKg=20.0,reps=10,leftReps=3,rightReps=4,perSideWeight=true,rir=5.0,completed=true))
        repo.finishWorkout(workout)
        val daily=db.dao().dailyVolumes(100,100).first().single()
        assertEquals(140.0,daily.volumeKg,0.0);assertEquals(0,daily.effectiveSets)
        val summary=db.dao().allTrainingSummaries(100,100).single();assertEquals(1,summary.workingSets)
        assertEquals(daily.volumeKg,summary.totalVolumeKg,0.0)
        assertEquals(daily.volumeKg,db.dao().recentWorkoutPerformances().first().single().volumeKg,0.0)
    }
    @Test fun comparisonFiltersBeforeTakingRecentRecords()=runTest {
        db.dao().insertWorkout(WorkoutEntity(dateEpochDay=1,startedAt=1,completed=true,bodyParts="胸、三头"))
        repeat(205){db.dao().insertWorkout(WorkoutEntity(dateEpochDay=(it+2).toLong(),startedAt=(it+2).toLong(),completed=true,bodyParts="背部"))}
        assertTrue(db.dao().recentWorkoutPerformances(200).first().none{it.dateEpochDay==1L})
        val chest=db.dao().recentWorkoutPerformancesForPart("胸部",5).first()
        assertEquals(listOf(1L),chest.map{it.dateEpochDay})
    }
    @Test fun numberBoundariesClampAndInvalidInputLeavesRecordUntouched()=runTest {
        val id=repo.addSet(exercise())
        repo.adjustSetReps(id,-1);assertEquals(0,db.dao().trainingSet(id)!!.reps)
        repo.adjustSetReps(id,Int.MAX_VALUE);assertEquals(1000,db.dao().trainingSet(id)!!.reps)
        repo.updateSetWeight(id,40.0)
        assertTrue(runCatching{repo.updateSetWeight(id,Double.NaN)}.isFailure)
        assertEquals(40.0,db.dao().trainingSet(id)!!.weightKg!!,0.0)
    }
    @Test fun historicalSummariesExcludeDraftsUnfinishedSetsAndWarmups()=runTest {
        val we=exercise();val dao=db.dao();val workout=dao.workoutExercise(we)!!.workoutId
        val done=repo.addSet(we);repo.updateSet(dao.trainingSet(done)!!.copy(weightKg=40.0,reps=10,completed=true))
        val unfinished=repo.addSet(we);repo.updateSet(dao.trainingSet(unfinished)!!.copy(weightKg=100.0,reps=10))
        val warmup=repo.addSet(we);repo.updateSet(dao.trainingSet(warmup)!!.copy(weightKg=20.0,reps=10,setType="热身组",completed=true))
        assertTrue(dao.dailyVolumes(100,100).first().isEmpty())
        repo.finishWorkout(workout)
        val volume=dao.dailyVolumes(100,100).first().single()
        assertEquals(400.0,volume.volumeKg,0.0)
        assertEquals(400.0,dao.muscleTotals(100,100).first().single().volumeKg,0.0)
        val summary=dao.allTrainingSummaries(100,100).single()
        assertEquals(volume.volumeKg,summary.totalVolumeKg,0.0)
        assertEquals(10,summary.totalReps)
        assertEquals(1,summary.workingSets)
    }
}
