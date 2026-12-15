package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.TrainingRecordRows
import com.fitlog.offline.session.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WorkoutOrderTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private val name="sort-${java.util.UUID.randomUUID()}.db"
    private lateinit var db:FitLogDatabase
    private lateinit var repo:FitLogRepository
    private fun open(){db=Room.databaseBuilder(context,FitLogDatabase::class.java,name).allowMainThreadQueries().build();repo=FitLogRepository(db)}
    @Before fun setup()=open()
    @After fun close(){db.close();context.deleteDatabase(name)}
    private suspend fun fixture():Long {
        val w=repo.startWorkout(day=100)
        repeat(4){i->
            val master=repo.saveCustomExercise(ExerciseEntity("e$i","动作$i",primaryMuscle="胸",equipment="杠铃",movementPattern="推"))
            val id=repo.addExercise(w,master.id)
            val set=repo.addSet(id)
            repo.updateSetWeight(set,40.0+i);repo.updateSetReps(set,8+i)
            repo.markSetCompleted(set,true,1000L+i*1000,100L+i*1000,1)
            if(i==1||i==2)repo.dao.updateWorkoutExercise(repo.dao.workoutExercise(id)!!.copy(supersetGroupId="pair"))
        }
        repo.dao.saveRuntime(repo.dao.runtimeOnce(w)!!.copy(selectedUnitKey="superset-pair"))
        return w
    }
    @Test fun reorderPersistsAcrossReopenAndPreservesAllSnapshotsTimersAndSelection()=runBlocking {
        val w=fixture();val rows=repo.dao.workoutExercisesOnce(w)
        val before=workoutUnitOrder(rows);val after=listOf(before[2],before[1],before[0])
        val sets=repo.dao.allSets();val runtime=repo.dao.runtimeOnce(w);val workout=repo.dao.workout(w)
        repo.reorderWorkoutUnits(w,before,after)
        db.close();open()
        assertEquals(after,workoutUnitOrder(repo.dao.workoutExercisesOnce(w)))
        assertEquals(rows.associate{it.id to it.copy(orderIndex=0)},repo.dao.workoutExercisesOnce(w).associate{it.id to it.copy(orderIndex=0)})
        assertEquals(sets,repo.dao.allSets());assertEquals(runtime,repo.dao.runtimeOnce(w));assertEquals(workout,repo.dao.workout(w))
        val template=repo.saveWorkoutAsTemplate(w,"排序模板")
        assertEquals(after.flatten().map{id->rows.first{it.id==id}.exerciseNameSnapshot},repo.dao.trainingTemplateExercises(template).map{it.exerciseNameSnapshot})
        val exported=TrainingRecordRows.build(listOf(workout!!),repo.dao.workoutExercisesOnce(w),sets,emptyList())
        assertEquals(after.flatten(),exported.map{it.workoutExerciseId}.distinct())
        val history=SessionUndoHistory()
        history.record(SessionUndoEntry({repo.reorderWorkoutUnits(w,after,before)},{repo.reorderWorkoutUnits(w,before,after)},"排序"))
        assertTrue(history.undo());assertEquals(before,workoutUnitOrder(repo.dao.workoutExercisesOnce(w)))
        assertTrue(history.redo());assertEquals(after,workoutUnitOrder(repo.dao.workoutExercisesOnce(w)))
        assertEquals(sets,repo.dao.allSets());assertEquals(runtime,repo.dao.runtimeOnce(w))
    }
    @Test fun staleStructureOrOrderAndInvalidPermutationsAreRejectedAtomically()=runBlocking {
        val w=fixture();val before=workoutUnitOrder(repo.dao.workoutExercisesOnce(w))
        suspend fun reject(expected:List<List<Long>>,target:List<List<Long>>){
            val snapshot=repo.dao.workoutExercisesOnce(w)
            try{repo.reorderWorkoutUnits(w,expected,target);fail("invalid order accepted")}catch(_:IllegalArgumentException){}
            assertEquals(snapshot,repo.dao.workoutExercisesOnce(w))
        }
        reject(before,listOf(before[0],before[0],before[2]))
        reject(before,before.flatMap{it.map(::listOf)})
        reject(before,listOf(before[0],before[1].reversed(),before[2]))
        repo.reorderWorkoutUnits(w,before,before.reversed())
        reject(before,before)
        val fresh=workoutUnitOrder(repo.dao.workoutExercisesOnce(w))
        repo.addExercise(w,repo.dao.workoutExercisesOnce(w).first().exerciseId!!)
        reject(fresh,fresh.reversed())
        val beforeSplit=workoutUnitOrder(repo.dao.workoutExercisesOnce(w))
        repo.clearSuperset(w,"pair")
        reject(beforeSplit,beforeSplit.reversed())
    }
}
