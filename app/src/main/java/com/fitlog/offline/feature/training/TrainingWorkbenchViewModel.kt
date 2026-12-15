package com.fitlog.offline.feature.training
import androidx.room.withTransaction

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.IntervalAnchor
import com.fitlog.offline.domain.IntervalClock
import com.fitlog.offline.domain.IntervalReading
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

interface WorkoutClock {
    fun wallMillis():Long
    fun elapsedMillis():Long
    fun bootId():Long
}

class DeviceWorkoutClock(context:Context):WorkoutClock {
    private companion object {val bootLock=Any()}
    private val boot=synchronized(bootLock){
        val count=runCatching{Settings.Global.getInt(context.applicationContext.contentResolver,Settings.Global.BOOT_COUNT,-1)}.getOrDefault(-1)
        if(count<0)-1L else {
            // Local identity is deliberately excluded from portable backups. Two devices
            // with the same numeric BOOT_COUNT must not share an elapsedRealtime anchor.
            val local=context.applicationContext.getSharedPreferences("clock_identity",Context.MODE_PRIVATE)
            val previous=local.getLong("token",-1L)
            if(local.getInt("boot_count",-1)==count&&previous>=0)previous
            else java.security.SecureRandom().nextLong().ushr(1).also{local.edit().putInt("boot_count",count).putLong("token",it).apply()}
        }
    }
    override fun wallMillis()=System.currentTimeMillis()
    override fun elapsedMillis()=SystemClock.elapsedRealtime()
    override fun bootId()=boot
}

internal data class WorkbenchState(
    val workout:WorkoutEntity?=null,
    val exercises:List<WorkoutExerciseEntity> = emptyList(),
    val sets:List<TrainingSetEntity> = emptyList(),
    val runtime:WorkoutRuntimeEntity?=null
) {
    val groups get()=exerciseDisplayGroups(exercises)
    val selectedGroup get()=groups.firstOrNull{it.key==runtime?.selectedUnitKey}?:groups.firstOrNull()
    val selectedSets get()=sets.filter{set->selectedGroup?.members?.any{it.id==set.workoutExerciseId}==true}
    val currentSet get()=selectedSets.firstOrNull{it.id==runtime?.activeSetId&&!it.completed}
        ?:selectedSets.firstOrNull{!it.completed}
}

/** Commands belong to the activity's ViewModel, not a recycled row or a page coroutine. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TrainingWorkbenchViewModel(
    private val repository:FitLogRepository,
    private val workoutId:Long,
    private val clock:WorkoutClock,
    queue:com.fitlog.offline.session.SessionWriteQueue?=null
):ViewModel() {
    private val dao=repository.dao
    private val ownsQueue=queue==null
    private val writer=queue?:com.fitlog.offline.session.SessionWriteQueue(viewModelScope)
    val error=writer.error
    val pending=writer.pending

    private val records=dao.workoutExercises(workoutId).flatMapLatest { exercises ->
        dao.setsForExercises(exercises.map{it.id}).map{exercises to it}
    }
    val state=combine(dao.workoutFlow(workoutId),records,dao.runtimeFlow(workoutId)){workout,rows,runtime->
        WorkbenchState(workout,rows.first,rows.second,runtime)
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),WorkbenchState())

    init {
        submit {
            dao.workoutExercisesOnce(workoutId).mapNotNull{it.supersetGroupId}.distinct().forEach{repository.synchronizeSuperset(workoutId,it)}
            repository.refreshIntervalAnchor(workoutId)
        }
    }

    private fun submit(action:suspend ()->Unit)=writer.submit(action)
    suspend fun flush()=writer.flush()

    var newBests:List<String> = emptyList()
        private set
    suspend fun finish(confirmed:Set<Long>):Map<Long,String>{
        writer.flush()
        var pending=emptyMap<Long,String>()
        writer.submit{
            repository.db.withTransaction{
                val workout=requireNotNull(dao.workout(workoutId))
                if(workout.completed){
                    if(workout.editing)repository.saveWorkoutEdit(workoutId)
                    return@withTransaction
                }
                val omissions=dao.workoutExercisesOnce(workoutId).flatMap{move->
                    dao.setsOnce(move.id).filterNot{it.completed}.map{it.id to "${move.exerciseNameSnapshot} · 第${it.setIndex}组"}
                }.toMap()
                if(confirmed.containsAll(omissions.keys)){
                    newBests=dao.newBests(workout)
                    repository.finishWorkout(workoutId)
                }else pending=omissions
            }
        }
        writer.flush()
        return pending
    }
    fun retry()=writer.retry()

    fun execute(action:suspend ()->Unit)=submit(action)

    /** Pin an implicit first selection before reordering, without resetting the active set. */
    fun retainSelection(key:String?) { if(key!=null)submit {
        val runtime=dao.runtimeOnce(workoutId)?:WorkoutRuntimeEntity(workoutId)
        if(runtime.selectedUnitKey!=key)dao.saveRuntime(runtime.copy(selectedUnitKey=key))
    } }

    fun selectUnit(key:String)=submit {
        val state=dao.runtimeOnce(workoutId)?:WorkoutRuntimeEntity(workoutId)
        dao.saveRuntime(state.copy(selectedUnitKey=key,activeSetId=null))
    }
    fun adjustWeight(id:Long,deltaKg:Double)=submit{repository.adjustSetWeight(id,deltaKg)}
    fun adjustReps(id:Long,delta:Int)=submit{repository.adjustSetReps(id,delta)}
    fun setWeight(id:Long,kg:Double?)=submit{repository.updateSetWeight(id,kg)}
    fun setReps(id:Long,reps:Int?)=submit{repository.updateSetReps(id,reps)}
    fun rounds(setId:Long)=dao.setRounds(setId)
    fun addSetRound(setId:Long)=submit{repository.addSetRound(setId,copyParent=true)}
    fun setRoundWeight(id:Long,kg:Double?)=submit{repository.setRoundWeight(id,kg)}
    fun setRoundReps(id:Long,reps:Int?)=submit{repository.setRoundReps(id,reps)}
    fun adjustRoundWeight(id:Long,delta:Double)=submit{repository.adjustRoundWeight(id,delta)}
    fun adjustRoundReps(id:Long,delta:Int)=submit{repository.adjustRoundReps(id,delta)}
    fun addSet(exerciseId:Long)=submit{repository.addSet(exerciseId)}
    fun addRound(groupId:String)=submit{repository.addSupersetRound(workoutId,groupId)}

    fun complete(id:Long,completed:Boolean,showWarmup:Boolean=true)=submit {
        TrainingSessionCommands(repository,clock,showWarmup).complete(id,completed)
    }

    fun interval(runtime:WorkoutRuntimeEntity?):IntervalReading {
        val anchor=runtime?.anchorWallMillis?.let{wall->
            IntervalAnchor(wall,runtime.anchorElapsedMillis?:0,runtime.anchorBootId?:-1)
        }
        return IntervalClock.read(anchor,clock.wallMillis(),clock.elapsedMillis(),clock.bootId())
    }

    override fun onCleared(){if(ownsQueue)writer.close();super.onCleared()}

    class Factory(private val repo:FitLogRepository,private val id:Long,private val clock:WorkoutClock,private val queue:com.fitlog.offline.session.SessionWriteQueue?=null):ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T:ViewModel> create(modelClass:Class<T>):T=TrainingWorkbenchViewModel(repo,id,clock,queue) as T
    }
}
