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
    val completed:Boolean,
    val left:Int?=null,val right:Int?=null,val extra:Boolean=false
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
            val setRounds=roundsBySet[set.id].orEmpty().filter{set.usesRounds()}.sortedBy{it.roundIndex}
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
        completed=set.completed,left=set.leftReps.takeIf{round==null},right=set.rightReps.takeIf{round==null},extra=exercise.weightedSnapshot==true
    )
}

fun TrainingSetEntity.usesRounds()=setType in listOf("递增组","递减组","超级组")
fun TrainingRecordRow.performanceText(repsOnly:Boolean,unit:String="kg"):String {
    val count=if(left!=null||right!=null)"左 ${left?:"—"} / 右 ${right?:"—"}次" else "${reps?.toString()?:"未记录"}次"
    if(repsOnly)return count
    val value=weightKg?.let{java.math.BigDecimal.valueOf(UnitConversions.weightFromKg(it,unit)).setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().let{v->v.setScale(maxOf(1,v.scale())).toPlainString()}}?:"未记录"
    return (if(perSideWeight)"单侧 "else if(extra)"额外负重 "else "")+"$value$unit × $count"
}
fun Int?.groupTimeText():String=this?.let{"${it}秒"}?:"未记录"
