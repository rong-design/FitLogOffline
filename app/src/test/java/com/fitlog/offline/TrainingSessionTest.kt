package com.fitlog.offline

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.feature.training.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
// This fixture owns its in-memory Room instance. Do not start the application-wide
// observers against a second database that Robolectric resets between tests.
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],application=android.app.Application::class)
class TrainingSessionTest {
    private lateinit var db:FitLogDatabase
    private lateinit var repo:FitLogRepository
    private val store=ViewModelStore()
    private class Clock:WorkoutClock {
        var wall=1_000_000L;var elapsed=10_000L;var boot=1L
        override fun wallMillis()=wall
        override fun elapsedMillis()=elapsed
        override fun bootId()=boot
    }
    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FitLogDatabase::class.java).allowMainThreadQueries().build()
        repo=FitLogRepository(db)
    }
    @After fun close(){store.clear();db.close();Dispatchers.resetMain()}
    private fun model(workout:Long,clock:Clock,key:String="main"):TrainingWorkbenchViewModel =
        TrainingWorkbenchViewModel(repo,workout,clock).also{store.put(key,it)}
    private suspend fun setupExercise(bodyweight:Boolean=false):Pair<Long,Long> {
        val exercise=repo.saveCustomExercise(ExerciseEntity(id="bench",name="卧推",primaryMuscle="胸部",equipment="杠铃",movementPattern="推",bodyweight=bodyweight))
        val workout=repo.startWorkout(day=100)
        return workout to repo.addExercise(workout,exercise.id)
    }

    @Test fun queuedInputIsCommittedBeforeCompletionAndDuplicateCompletionIsIdempotent()=runTest {
        val (workout,exercise)=setupExercise();val id=repo.addSet(exercise)
        val clock=Clock();val model=model(workout,clock)
        model.setWeight(id,40.0);model.setReps(id,8)
        repeat(20){model.adjustWeight(id,0.5)}
        model.complete(id,true);model.flush()
        val completed=db.dao().trainingSet(id)!!
        assertEquals(50.0,completed.weightKg!!,0.0);assertEquals(8,completed.reps);assertTrue(completed.completed)
        assertEquals(10_000L,completed.completionElapsedMillis)
        clock.wall+=100_000;clock.elapsed+=100_000
        model.complete(id,true);model.flush()
        assertEquals(completed,db.dao().trainingSet(id))
    }

    @Test fun monotonicAnchorSurvivesWallClockChangeRecreationSelectionAndUndo()=runTest {
        val (workout,exercise)=setupExercise();val first=repo.addSet(exercise);val second=repo.addSet(exercise)
        val clock=Clock();val model=model(workout,clock)
        model.setWeight(first,40.0);model.setReps(first,10);model.complete(first,true);model.flush()
        clock.wall-=600_000;clock.elapsed+=102_000
        assertEquals(102L,model.interval(db.dao().runtimeOnce(workout)).seconds)
        model.selectUnit("exercise-$exercise");model.setWeight(first,42.5);model.flush()
        assertEquals(first,db.dao().runtimeOnce(workout)!!.anchorSetId)
        model.setWeight(second,40.0);model.setReps(second,8);model.complete(second,true);model.flush()
        assertEquals(102,db.dao().trainingSet(second)!!.groupTimeSeconds)
        assertEquals(second,db.dao().runtimeOnce(workout)!!.anchorSetId)
        val recreated=model(workout,clock,"recreated");recreated.flush()
        assertEquals(0L,recreated.interval(db.dao().runtimeOnce(workout)).seconds)
        model.complete(second,false);model.flush()
        assertEquals(first,db.dao().runtimeOnce(workout)!!.anchorSetId)
        assertEquals(102L,model.interval(db.dao().runtimeOnce(workout)).seconds)
    }

    @Test fun missingInputDoesNotQueueCompletionOrBlockCorrectedWrites()=runTest {
        val (workout,exercise)=setupExercise();val id=repo.addSet(exercise);val model=model(workout,Clock())
        model.complete(id,true)
        model.flush();assertNotNull(model.error.value)
        assertFalse(db.dao().trainingSet(id)!!.completed)
        model.setWeight(id,40.0);model.setReps(id,10);model.flush()
        assertFalse(db.dao().trainingSet(id)!!.completed)
        model.complete(id,true);model.flush()
        assertTrue(db.dao().trainingSet(id)!!.completed)
        assertNull(model.error.value)
    }

    @Test fun addingDeletingAndReaddingNeverResetsCompletionAnchor()=runTest {
        val (workout,exercise)=setupExercise();val first=repo.addSet(exercise);val clock=Clock();val vm=model(workout,clock)
        vm.setWeight(first,40.0);vm.setReps(first,10);vm.complete(first,true);vm.flush()
        clock.elapsed+=60_000;clock.wall+=60_000
        val added=repo.addSet(exercise)
        assertEquals(60L,vm.interval(db.dao().runtimeOnce(workout)).seconds)
        val removed=repo.deleteSet(added)!!;clock.elapsed+=30_000;clock.wall+=30_000
        repo.addSet(exercise)
        assertEquals(90L,vm.interval(db.dao().runtimeOnce(workout)).seconds)
        repo.restoreSet(removed)
        assertEquals(first,db.dao().runtimeOnce(workout)!!.anchorSetId)
        val next=db.dao().setsOnce(exercise).last();vm.complete(next.id,true);vm.flush()
        clock.elapsed+=5_000;clock.wall+=5_000
        repo.deleteSet(next.id)
        assertEquals(95L,vm.interval(db.dao().runtimeOnce(workout)).seconds)
        repo.deleteSet(first)
        assertNull(vm.interval(db.dao().runtimeOnce(workout)).seconds)
    }

    @Test fun historicalSemanticsAndFinishedTimingSurviveMasterChanges()=runTest {
        val (workout,exercise)=setupExercise(bodyweight=true);val id=repo.addSet(exercise)
        val clock=Clock();val model=model(workout,clock)
        model.setReps(id,12);model.complete(id,true);model.flush();repo.finishWorkout(workout)
        val before=db.dao().trainingSet(id)!!
        db.dao().updateExercise(db.dao().exercise("bench")!!.copy(bodyweight=false,weightedExercise=true,perSideWeight=true))
        model.setWeight(id,100.0);model.setReps(id,15);model.complete(id,false);model.flush()
        val after=db.dao().trainingSet(id)!!
        assertNull(after.weightKg);assertFalse(after.perSideWeight)
        assertEquals(before.completedAt,after.completedAt)
        assertEquals(before.completionElapsedMillis,after.completionElapsedMillis)
        assertEquals(before.groupTimeSeconds,after.groupTimeSeconds)
    }

    @Test fun supersetHasOneCanonicalIntervalAndOneCompletionSequencePerRound()=runTest {
        val (workout,first)=setupExercise()
        val second=repo.addExercise(workout,"bench")
        repo.toggleSuperset(db.dao().workoutExercise(first)!!)
        val group=db.dao().workoutExercise(first)!!.supersetGroupId!!
        repo.addSupersetRound(workout,group)
        val rows=db.dao().setsForExercisesOnce(listOf(first,second))
        val clock=Clock();val model=model(workout,clock)
        rows.forEach{model.setWeight(it.id,20.0);model.setReps(it.id,10)}
        model.complete(rows.first().id,true);model.flush()
        val completed=db.dao().setsForExercisesOnce(listOf(first,second))
        assertTrue(completed.all{it.completed})
        assertEquals(1,completed.mapNotNull{it.completionSequence}.distinct().size)
        assertEquals(1,completed.count{it.groupTimeSeconds!=null})
        clock.elapsed+=1000;clock.wall+=1000
        model.complete(rows.first().id,true);model.flush()
        assertEquals(completed,db.dao().setsForExercisesOnce(listOf(first,second)))
        repo.addSupersetRound(workout,group)
        assertEquals(1L,model.interval(db.dao().runtimeOnce(workout)).seconds)
        repo.deleteSupersetRound(workout,group,2)
        clock.elapsed+=2_000;clock.wall+=2_000
        repo.addSupersetRound(workout,group)
        assertEquals(3L,model.interval(db.dao().runtimeOnce(workout)).seconds)
    }
}
