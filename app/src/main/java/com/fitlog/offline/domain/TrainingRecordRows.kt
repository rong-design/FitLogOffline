package com.fitlog.offline.domain

import com.fitlog.offline.data.TrainingSetEntity
import com.fitlog.offline.data.TrainingSetRoundEntity
import com.fitlog.offline.data.WorkoutEntity
import com.fitlog.offline.data.WorkoutExerciseEntity
import java.time.LocalDate

data class TrainingRecordRow(
    val workoutId:Long,
    val date:String,
    val workoutExerciseId:Long,
    val exerciseName:String,
    val exerciseOrder:Int,
    val setId:Long,
    val setIndex:Int,
    val setType:String,
    val roundId:Long?,
    val roundIndex:Int,
    val weightKg:Double?,
    val reps:Int?,
    val groupTimeSeconds:Int?,
    val notes:String,
    val supersetGroupId:String?,
    val perSideWeight:Boolean,
    val completed:Boolean
)

object TrainingRecordRows {
    fun build(
        workouts:List<WorkoutEntity>,
        exercises:List<WorkoutExerciseEntity>,
        sets:List<TrainingSetEntity>,
        rounds:List<TrainingSetRoundEntity>
    ):List<TrainingRecordRow> {
        val workoutsById=workouts.associateBy{it.id}
        val exercisesById=exercises.associateBy{it.id}
        val roundsBySet=rounds.groupBy{it.trainingSetId}
        return sets.mapNotNull{set->
            val exercise=exercisesById[set.workoutExerciseId]?:return@mapNotNull null
            val workout=workoutsById[exercise.workoutId]?:return@mapNotNull null
            val setRounds=roundsBySet[set.id].orEmpty().sortedBy{it.roundIndex}
            if(setRounds.isEmpty())listOf(row(workout,exercise,set,null,1,set.weightKg,set.reps,set.groupTimeSeconds))
            else setRounds.map{round->
                row(
                    workout,exercise,set,round,round.roundIndex,round.weightKg,round.reps,
                    set.groupTimeSeconds.takeIf{round.roundIndex==1}
                )
            }
        }.flatten().sortedWith(compareBy<TrainingRecordRow>({workoutsById[it.workoutId]?.dateEpochDay},{workoutsById[it.workoutId]?.startedAt},{it.exerciseOrder},{it.setIndex},{it.roundIndex}))
    }

    private fun row(
        workout:WorkoutEntity,
        exercise:WorkoutExerciseEntity,
        set:TrainingSetEntity,
        round:TrainingSetRoundEntity?,
        roundIndex:Int,
        weightKg:Double?,
        reps:Int?,
        groupTimeSeconds:Int?
    )=TrainingRecordRow(
        workoutId=workout.id,
        date=LocalDate.ofEpochDay(workout.dateEpochDay).toString(),
        workoutExerciseId=exercise.id,
        exerciseName=exercise.exerciseNameSnapshot,
        exerciseOrder=exercise.orderIndex,
        setId=set.id,
        setIndex=set.setIndex,
        setType=if(exercise.supersetGroupId!=null)"超级组" else set.setType,
        roundId=round?.id,
        roundIndex=roundIndex,
        weightKg=weightKg,
        reps=reps,
        groupTimeSeconds=groupTimeSeconds,
        notes=set.notes,
        supersetGroupId=exercise.supersetGroupId,
        perSideWeight=set.perSideWeight,
        completed=set.completed
    )
}

fun TrainingRecordRow.performanceText(repsOnly:Boolean):String =
    if(repsOnly) "${reps?.toString()?:"未记录"}次"
    else "${if(perSideWeight)"单侧 " else ""}${weightKg?.let{UnitConversions.oneDecimal(it)}?.toString()?:"未记录"}kg × ${reps?.toString()?:"未记录"}次"

fun Int?.groupTimeText():String=this?.let{"${it}秒"}?:"未记录"
