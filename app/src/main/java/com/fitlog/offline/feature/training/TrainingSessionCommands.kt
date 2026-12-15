package com.fitlog.offline.feature.training

import androidx.room.withTransaction
import com.fitlog.offline.domain.usesRounds
import com.fitlog.offline.data.*

internal data class NoticeItem(val exercise:WorkoutExerciseEntity,val set:TrainingSetEntity,val round:TrainingSetRoundEntity?=null) {
    val key get()="${set.id}:${round?.id?:0}"
    val weight get()=round?.weightKg?:set.weightKg.takeIf{round==null}
    val reps get()=round?.reps?:set.reps.takeIf{round==null}
    val bodyweight get()=exercise.bodyweightSnapshot?: (exercise.recordTypeSnapshot=="自重×次数")
    val missing get()=when{reps==null->"请填写次数";!bodyweight&&weight==null->"请填写重量";else->null}
}
internal data class NoticeSnapshot(val workout:WorkoutEntity,val runtime:WorkoutRuntimeEntity?,val group:ExerciseDisplayGroup?,val representative:TrainingSetEntity?,val items:List<NoticeItem>,val total:Int,val hasSets:Boolean,val ordinal:Int=0)

/** One transaction and one completion policy for the editor and notification. */
internal class TrainingSessionCommands(private val repo:FitLogRepository,private val clock:WorkoutClock,private val showWarmup:Boolean=true) {
    private val dao=repo.dao
    suspend fun snapshot(workoutId:Long):NoticeSnapshot?=repo.db.withTransaction {
        val workout=dao.workout(workoutId)?:return@withTransaction null
        val exercises=dao.workoutExercisesOnce(workoutId)
        val groups=exerciseDisplayGroups(exercises)
        val sets=dao.setsForExercisesOnce(exercises.map{it.id})
        val runtime=dao.runtimeOnce(workoutId)
        fun pending(g:ExerciseDisplayGroup)=sets.filter{it.workoutExerciseId==g.members.last().id&&(showWarmup||it.setType!="热身组")}.sortedBy{it.setIndex}.filter{s->
            g.members.any{e->sets.any{it.workoutExerciseId==e.id&&it.setIndex==s.setIndex&&!it.completed}}
        }
        val selected=groups.firstOrNull{it.key==runtime?.selectedUnitKey}?:groups.firstOrNull()
        val group=selected?.takeIf{pending(it).isNotEmpty()}?:groups.firstOrNull{pending(it).isNotEmpty()}
        val active=group?.let{g->pending(g).firstOrNull{s->sets.any{it.id==runtime?.activeSetId&&it.setIndex==s.setIndex&&g.members.any{e->e.id==it.workoutExerciseId}}}?:pending(g).firstOrNull()}
        val items=if(active==null)emptyList()else group.members.flatMap{e->
            val set=sets.firstOrNull{it.workoutExerciseId==e.id&&it.setIndex==active.setIndex}
            if(set==null)emptyList()else {
                val rounds=if(set.usesRounds())dao.setRoundsOnce(set.id)else emptyList()
                if(rounds.isEmpty())listOf(NoticeItem(e,set))else rounds.map{NoticeItem(e,set,it)}
            }
        }
        NoticeSnapshot(workout,runtime,group,active,items,group?.let{g->sets.count{it.workoutExerciseId==g.members.last().id&&(showWarmup||it.setType!="热身组")}}?:0,sets.isNotEmpty(),
            if(active==null)0 else sets.count{it.workoutExerciseId==active.workoutExerciseId&&it.setIndex<=active.setIndex&&(showWarmup||it.setType!="热身组")})
    }
    suspend fun complete(id:Long,completed:Boolean)=repo.db.withTransaction {
        val set=dao.trainingSet(id)?:return@withTransaction
        val exercise=dao.workoutExercise(set.workoutExerciseId)?:return@withTransaction
        val workout=dao.workout(exercise.workoutId)?:return@withTransaction
        val members=dao.workoutExercisesOnce(workout.id).filter{exercise.supersetGroupId!=null&&it.supersetGroupId==exercise.supersetGroupId}
        val grouped=members.size>1
        if(completed) {
            (if(grouped)members else listOf(exercise)).forEach{e->
                val row=requireNotNull(dao.setsOnce(e.id).firstOrNull{it.setIndex==set.setIndex})
                val rounds=if(row.usesRounds())dao.setRoundsOnce(row.id)else emptyList()
                val items=if(rounds.isEmpty())listOf(NoticeItem(e,row))else rounds.map{NoticeItem(e,row,it)}
                items.forEach{item->require(item.missing==null){"${e.exerciseNameSnapshot}${item.round?.let{" 第${it.roundIndex}轮"}?:""}：${item.missing}"}}
            }
        }
        if(grouped) {
            val error=repo.completeSupersetRound(workout.id,requireNotNull(exercise.supersetGroupId),set.setIndex,emptyList(),completed,clock.wallMillis(),clock.elapsedMillis(),clock.bootId())
            require(error==null){error?:"保存失败"}
        } else repo.markSetCompleted(id,completed,clock.wallMillis(),clock.elapsedMillis(),clock.bootId())
        val runtime=dao.runtimeOnce(workout.id)?:WorkoutRuntimeEntity(workout.id)
        if(!workout.completed&&completed) {
            val next=snapshot(workout.id)
            dao.saveRuntime(runtime.copy(selectedUnitKey=next?.group?.key?:runtime.selectedUnitKey,activeSetId=next?.representative?.id))
        } else dao.saveRuntime(runtime.copy(activeSetId=null))
    }
}
