package com.fitlog.offline.data

import androidx.room.withTransaction
import com.fitlog.offline.domain.usesRounds
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.domain.decimal
import com.fitlog.offline.domain.sessionFact
import com.fitlog.offline.domain.TrainingCalculations

internal data class PreviousValue(val target:Long,val roundId:Long?,val movement:String,val index:Int,
    val round:Int?,val kg:Double?,val reps:Int?,val body:Boolean,val canFill:Boolean){
    fun text(unit:String)="$movement · 第${index}组"+(round?.let{" / ${it}轮"}?:"")+"  "+
        (if(body)"自重" else kg?.let{decimal(UnitConversions.weightFromKg(it,unit))+" $unit"}?:"—")+" × "+(reps?:"—")
}

// Match movement identity and the same set/round. Never copy flags, completion times or notes.
internal suspend fun FitLogRepository.previousValues(workoutId:Long,members:List<Long>,index:Int,apply:Boolean=false)=db.withTransaction{
    val w=requireNotNull(dao.workout(workoutId))
    val values=mutableListOf<PreviousValue>()
    if(w.completed&&!w.editing)return@withTransaction values.toList()
    for(id in members){
        val move=dao.workoutExercise(id)?.takeIf{it.workoutId==workoutId}?:continue
        val previous=dao.previousExercise(move.exerciseId?:continue,w.id,w.dateEpochDay,w.startedAt)?:continue
        val target=dao.setsOnce(id).firstOrNull{it.setIndex==index&&!it.completed}?:continue
        val source=dao.setsOnce(previous.id).firstOrNull{it.setIndex==index&&it.completed}?:continue
        if((target.setType=="热身组")!=(source.setType=="热身组"))continue
        val body=move.bodyweightSnapshot?:(move.recordTypeSnapshot=="自重×次数")
        if(body!=(previous.bodyweightSnapshot?:(previous.recordTypeSnapshot=="自重×次数"))||target.perSideWeight!=source.perSideWeight)continue
        val old=if(source.usesRounds())dao.setRoundsOnce(source.id)else emptyList()
        val current=if(target.usesRounds())dao.setRoundsOnce(target.id)else emptyList()
        if(old.isEmpty()!=current.isEmpty())continue
        val slots:List<TrainingSetRoundEntity?> = current.ifEmpty{listOf(null)}
        for(r in slots){
            val prior=if(r!=null)old.find{it.roundIndex==r.roundIndex}?:continue else null
            val kg=if(body)null else if(prior!=null)prior.weightKg else source.weightKg
            val reps=if(prior!=null)prior.reps else source.reps
            val weight=if(r!=null)r.weightKg else target.weightKg
            val count=if(r!=null)r.reps else target.reps
            val fill=(weight==null&&kg!=null)||(count==null&&reps!=null)
            values+=PreviousValue(target.id,r?.id,move.exerciseNameSnapshot,index,r?.roundIndex,kg,reps,body,fill)
            if(!apply||!fill)continue
            if(r!=null)dao.updateSetRound(r.copy(weightKg=weight?:kg,reps=count?:reps))
            if(r==null||r==current.first()){
                val value=weight?:kg
                dao.updateSet(target.copy(weightKg=value,reps=count?:reps,
                    extraLoadKg=if(move.weightedSnapshot==true)value else target.extraLoadKg,
                    startedAt=if(w.completed)target.startedAt else target.startedAt?:System.currentTimeMillis()))
            }
        }
    }
    values.toList()
}

/** Call before marking the workout complete, so it cannot compete against itself. */
internal suspend fun FitLogDao.newBests(workout:WorkoutEntity):List<String>{
    val exercises=workoutExercisesOnce(workout.id).associateBy{it.id}
    return sessionFact(workout).exercises.mapNotNull{move->
        val id=exercises[move.id]?.exerciseId?:return@mapNotNull null
        val active=move.rows.filter{it.working}
        if(active.isEmpty())return@mapNotNull null
        val title=move.name
        if(active.first().body){
            val best=bestReps(id)?:return@mapNotNull null
            val n=active.mapNotNull{it.reps}.maxOrNull()?:return@mapNotNull null
            return@mapNotNull if(n>best)"$title · 自重次数新高" else null
        }
        val old=exerciseHistoryBest(id)
        val kg=active.mapNotNull{it.kg}.maxOrNull()?:return@mapNotNull null
        val rm=active.mapNotNull{TrainingCalculations.estimatedOneRm(it.kg?:0.0,it.reps?:0)}.maxOrNull()
        when{
            old.maxWeightKg!=null&&kg>old.maxWeightKg->"$title · 重量新高"
            old.maxOneRm!=null&&rm!=null&&rm>UnitConversions.oneDecimal(old.maxOneRm)->"$title · 估算 1RM 新高"
            else->null
        }
    }.distinct()
}
