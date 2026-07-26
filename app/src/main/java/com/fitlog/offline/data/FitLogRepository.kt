package com.fitlog.offline.data

import androidx.room.withTransaction
import com.fitlog.offline.domain.Nutrition
import com.fitlog.offline.domain.NutritionCalculations
import com.fitlog.offline.domain.TrainingCalculations
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

enum class CopyMode { APPEND, REPLACE }
data class FoodCopyUndo(val targetDay:Long,val meal:String?,val previousEntries:List<FoodEntryEntity>)
data class WorkoutSnapshot(
    val workout:WorkoutEntity,
    val exercises:List<WorkoutExerciseEntity>,
    val sets:List<TrainingSetEntity>,
    val rounds:List<TrainingSetRoundEntity>
)
data class WorkoutExerciseSnapshot(
    val exercise:WorkoutExerciseEntity,
    val sets:List<TrainingSetEntity>,
    val rounds:List<TrainingSetRoundEntity>,
    val relatedExercises:List<WorkoutExerciseEntity>
)
data class SupersetSetInput(val setId:Long,val weightKg:Double?,val reps:Int?)
data class SupersetRoundSnapshot(
    val workoutId:Long,
    val groupId:String,
    val sets:List<TrainingSetEntity>,
    val rounds:List<TrainingSetRoundEntity>
)

class FitLogRepository(private val db:FitLogDatabase) {
    val dao=db.dao()
    private val setWriteMutex=Mutex()
    private val deletedRoundCache=mutableMapOf<Long,List<TrainingSetRoundEntity>>()

    suspend fun saveCustomExercise(item:ExerciseEntity):ExerciseEntity { require(item.name.isNotBlank());val normalized=if(item.bodyweight)item.copy(weightedExercise=false,extraLoadAllowed=false,perSideWeight=false,recordType="自重×次数")else item;val saved=normalized.copy(id=normalized.id.ifBlank{"user-ex-${UUID.randomUUID()}"},builtIn=false,userCreated=true,updatedAt=System.currentTimeMillis());if(dao.exercise(saved.id)==null)dao.insertExercise(saved)else dao.updateExercise(saved);return saved }
    suspend fun copyExercise(id:String)=dao.exercise(id)?.let{saveCustomExercise(it.copy(id="",name="${it.name}（副本）",favorite=false,deleted=false,usageCount=0,lastUsedAt=null))}
    suspend fun deleteExercise(id:String)=db.withTransaction { val x=dao.exercise(id)?:return@withTransaction;if(!x.builtIn&&dao.exerciseReferenceCount(id)==0)dao.hardDeleteExercise(id) else dao.setExerciseDeleted(id,true) }
    suspend fun saveCustomFood(item:FoodIngredientEntity):FoodIngredientEntity { require(item.name.isNotBlank());require(listOf(item.kcal100,item.protein100,item.carbs100,item.fat100,item.fiber100).all{it in 0.0..1000.0});require(item.sodium100==null||item.sodium100 in 0.0..40000.0);val saved=item.copy(id=item.id.ifBlank{"user-food-${UUID.randomUUID()}"},builtIn=false,userCreated=true,updatedAt=System.currentTimeMillis());if(dao.food(saved.id)==null)dao.insertFood(saved)else dao.updateFood(saved);return saved }
    suspend fun copyFood(id:String)=dao.food(id)?.let{saveCustomFood(it.copy(id="",name="${it.name}（副本）",favorite=false,deleted=false,usageCount=0,lastUsedAt=null))}
    suspend fun deleteFood(id:String)=db.withTransaction { val x=dao.food(id)?:return@withTransaction;if(!x.builtIn&&dao.foodReferenceCount(id)==0)dao.hardDeleteFood(id) else dao.setFoodDeleted(id,true) }

    suspend fun startWorkout(name:String="力量训练",bodyParts:String="",day:Long,notes:String="",readiness:Int?=null):Long=dao.insertWorkout(WorkoutEntity(dateEpochDay=day,startedAt=System.currentTimeMillis(),name=name.ifBlank{"力量训练"},bodyParts=bodyParts,notes=notes,readiness=readiness))
    suspend fun addExercise(workoutId:Long,exerciseId:String,atIndex:Int?=null):Long=db.withTransaction { val ex=requireNotNull(dao.exercise(exerciseId));val rows=dao.workoutExercisesOnce(workoutId);val order=(atIndex?:rows.size).coerceIn(0,rows.size);if(order<rows.size)dao.expandWorkoutExerciseIndices(workoutId,order);val id=dao.insertWorkoutExercise(WorkoutExerciseEntity(workoutId=workoutId,exerciseId=ex.id,orderIndex=order,exerciseNameSnapshot=ex.name,muscleSnapshot=ex.primaryMuscle,recordTypeSnapshot=ex.recordType));dao.updateExercise(ex.copy(usageCount=ex.usageCount+1,lastUsedAt=System.currentTimeMillis()));id }
    suspend fun deleteWorkoutExercise(item:WorkoutExerciseEntity):WorkoutExerciseSnapshot=db.withTransaction {
        val sets=dao.setsOnce(item.id)
        val rows=dao.workoutExercisesOnce(item.workoutId)
        val related=rows.filter{item.supersetGroupId!=null&&it.supersetGroupId==item.supersetGroupId}
        val snapshot=WorkoutExerciseSnapshot(item,sets,sets.flatMap{dao.setRoundsOnce(it.id)},related)
        dao.deleteWorkoutExercise(item)
        dao.compactWorkoutExerciseIndices(item.workoutId,item.orderIndex)
        val remaining=related.filter{it.id!=item.id}
        if(remaining.size==1)dao.updateWorkoutExercise(remaining.single().copy(supersetGroupId=null))
        dao.workout(item.workoutId)?.takeIf{it.completed&&!it.editing}?.let{recomputeTrainingSummary(it.dateEpochDay)}
        snapshot
    }
    suspend fun restoreWorkoutExercise(snapshot:WorkoutExerciseSnapshot)=db.withTransaction {
        dao.expandWorkoutExerciseIndices(snapshot.exercise.workoutId,snapshot.exercise.orderIndex)
        dao.insertWorkoutExercise(snapshot.exercise)
        snapshot.sets.forEach{dao.insertSet(it)}
        snapshot.rounds.forEach{dao.insertSetRound(it)}
        snapshot.relatedExercises.filter{it.id!=snapshot.exercise.id}.forEach{related->dao.workoutExercise(related.id)?.let{dao.updateWorkoutExercise(it.copy(supersetGroupId=related.supersetGroupId))}}
        dao.workout(snapshot.exercise.workoutId)?.takeIf{it.completed&&!it.editing}?.let{recomputeTrainingSummary(it.dateEpochDay)}
    }
    suspend fun addSet(workoutExerciseId:Long,defaultRestSeconds:Int=0,atIndex:Int?=null):Long=db.withTransaction {
        val old=dao.setsOnce(workoutExerciseId)
        val index=(atIndex?:old.size+1).coerceIn(1,old.size+1)
        val exercise=dao.workoutExercise(workoutExerciseId)?.exerciseId?.let{dao.exercise(it)}
        val previous=old.filter{it.setIndex<index}.maxByOrNull{it.setIndex}
        val bodySnapshot=if(exercise?.weightedExercise==true&&exercise.bodyweight.not())dao.latestBodyOnce()?.weightKg else null
        if(index<=old.size)dao.expandSetIndices(workoutExerciseId,index)
        val draft=previous?.copy(
            id=0,
            setIndex=index,
            completed=false,
            startedAt=null,
            completedAt=null,
            groupTimeSeconds=null,
            restSeconds=defaultRestSeconds,
            bodyweightSnapshotKg=bodySnapshot
        )?:TrainingSetEntity(
            workoutExerciseId=workoutExerciseId,setIndex=index,setType="正式组",
            weightKg=null,reps=null,rir=null,rpe=null,
            perSideWeight=exercise?.perSideWeight?:false,
            separateSides=false,restSeconds=defaultRestSeconds,groupTimeSeconds=null,
            bodyweightSnapshotKg=bodySnapshot,
            extraLoadKg=null
        )
        val id=dao.insertSet(draft)
        previous?.let{source->dao.setRoundsOnce(source.id).forEach{round->dao.insertSetRound(round.copy(id=0,trainingSetId=id))}}
        id
    }
    private suspend fun supersetMembers(workoutId:Long,groupId:String)=dao.workoutExercisesOnce(workoutId)
        .filter{it.supersetGroupId==groupId}
        .sortedBy{it.orderIndex}

    private suspend fun newSupersetSet(member:WorkoutExerciseEntity,setIndex:Int,previous:TrainingSetEntity?=null):TrainingSetEntity {
        val exercise=member.exerciseId?.let{dao.exercise(it)}
        val bodySnapshot=if(exercise?.weightedExercise==true&&!exercise.bodyweight)dao.latestBodyOnce()?.weightKg else null
        return previous?.copy(
            id=0,
            setIndex=setIndex,
            setType="超级组",
            completed=false,
            startedAt=null,
            completedAt=null,
            groupTimeSeconds=null,
            restSeconds=0,
            bodyweightSnapshotKg=bodySnapshot
        )?:TrainingSetEntity(
            workoutExerciseId=member.id,
            setIndex=setIndex,
            setType="超级组",
            perSideWeight=exercise?.perSideWeight?:false,
            groupTimeSeconds=null,
            bodyweightSnapshotKg=bodySnapshot
        )
    }

    private suspend fun alignSupersetRounds(workoutId:Long,groupId:String) {
        val members=supersetMembers(workoutId,groupId)
        if(members.size<2)return
        val setsByMember=members.associateWith{dao.setsOnce(it.id)}
        val maxIndex=setsByMember.values.flatten().maxOfOrNull{it.setIndex}?:return
        for(index in 1..maxIndex) {
            members.forEach{member->
                val existing=setsByMember.getValue(member).firstOrNull{it.setIndex==index}
                if(existing==null) {
                    val previous=setsByMember.getValue(member).filter{it.setIndex<index}.maxByOrNull{it.setIndex}
                    dao.insertSet(newSupersetSet(member,index,previous))
                }
                else if(existing.setType!="超级组")dao.updateSet(existing.copy(setType="超级组"))
            }
        }
    }

    suspend fun synchronizeSuperset(workoutId:Long,groupId:String)=db.withTransaction {
        alignSupersetRounds(workoutId,groupId)
    }

    suspend fun addSupersetRound(workoutId:Long,groupId:String):List<Long> = db.withTransaction {
        val members=supersetMembers(workoutId,groupId)
        require(members.size>=2)
        alignSupersetRounds(workoutId,groupId)
        val nextIndex=(members.flatMap{dao.setsOnce(it.id)}.maxOfOrNull{it.setIndex}?:0)+1
        members.map{member->
            val previous=dao.setsOnce(member.id).maxByOrNull{it.setIndex}
            dao.insertSet(newSupersetSet(member,nextIndex,previous))
        }
    }

    suspend fun deleteSupersetRound(workoutId:Long,groupId:String,setIndex:Int):SupersetRoundSnapshot=db.withTransaction {
        val members=supersetMembers(workoutId,groupId)
        require(members.size>=2)
        val sets=members.mapNotNull{member->dao.setsOnce(member.id).firstOrNull{it.setIndex==setIndex}}
        require(sets.size==members.size)
        val snapshot=SupersetRoundSnapshot(workoutId,groupId,sets,sets.flatMap{dao.setRoundsOnce(it.id)})
        sets.forEach{set->
            dao.deleteSet(set)
            dao.compactSetIndices(set.workoutExerciseId,setIndex)
        }
        members.forEach{recomputeWorkoutSummaryForSet(it.id)}
        snapshot
    }

    suspend fun restoreSupersetRound(snapshot:SupersetRoundSnapshot)=db.withTransaction {
        val members=supersetMembers(snapshot.workoutId,snapshot.groupId)
        snapshot.sets.sortedBy{it.workoutExerciseId}.forEach{set->
            dao.expandSetIndices(set.workoutExerciseId,set.setIndex)
            dao.insertSet(set)
        }
        snapshot.rounds.forEach{dao.insertSetRound(it)}
        members.forEach{recomputeWorkoutSummaryForSet(it.id)}
    }

    suspend fun completeSupersetRound(
        workoutId:Long,
        groupId:String,
        setIndex:Int,
        inputs:List<SupersetSetInput>,
        completed:Boolean,
        now:Long=System.currentTimeMillis()
    )=db.withTransaction {
        val members=supersetMembers(workoutId,groupId)
        require(members.size>=2)
        alignSupersetRounds(workoutId,groupId)
        val sets=members.map{member->requireNotNull(dao.setsOnce(member.id).firstOrNull{it.setIndex==setIndex})}
        val inputById=inputs.associateBy{it.setId}
        val exercises=members.associateWith{member->member.exerciseId?.let{dao.exercise(it)}}
        inputs.forEach{input->
            require((input.weightKg?:0.0) in 0.0..2000.0)
            require((input.reps?:0) in 0..1000)
        }
        val missing=if(completed) {
            sets.mapIndexedNotNull{index,set->
                val input=inputById[set.id]
                val weight=if(input!=null)input.weightKg else set.weightKg
                val reps=if(input!=null)input.reps else set.reps
                val bodyweight=exercises[members[index]]?.bodyweight==true||members[index].recordTypeSnapshot=="自重×次数"
                when {
                    reps==null -> "${members[index].exerciseNameSnapshot}次数"
                    !bodyweight&&weight==null -> "${members[index].exerciseNameSnapshot}重量"
                    else -> null
                }
            }
        } else emptyList()
        val validationError=missing.takeIf{it.isNotEmpty()}?.let{"请填写：${it.joinToString("、")}"}
        val changeCompletion=validationError==null
        val workout=requireNotNull(dao.workout(workoutId))
        val canonical=sets.last()
        val previousCanonical=if(setIndex>1) {
            dao.setsOnce(members.last().id).firstOrNull{it.setIndex==setIndex-1}
        } else null
        val previousCompletedAt=previousCanonical?.completedAt?:if(setIndex==1) {
            val firstOrder=members.first().orderIndex
            dao.workoutExercisesOnce(workoutId)
                .filter{it.orderIndex<firstOrder}
                .flatMap{dao.setsOnce(it.id)}
                .mapNotNull{it.completedAt}
                .maxOrNull()
                ?:workout.startedAt
        } else null
        val existingGroupTime=sets.mapNotNull{it.groupTimeSeconds}.lastOrNull()
        val recordedGroupTime=when {
            existingGroupTime!=null -> existingGroupTime
            !completed||workout.completed -> null
            previousCompletedAt!=null -> ((now-previousCompletedAt)/1000L).coerceIn(0,3600).toInt()
            else -> null
        }
        sets.forEachIndexed{index,set->
            val member=members[index]
            val exercise=exercises[member]
            val input=inputById[set.id]
            val requestedWeight=if(input!=null)input.weightKg else set.weightKg
            val savedWeight=if(exercise?.bodyweight==true)null else requestedWeight
            val saved=set.copy(
                setType="超级组",
                weightKg=savedWeight,
                extraLoadKg=if(exercise?.weightedExercise==true)savedWeight else null,
                reps=if(input!=null)input.reps else set.reps,
                completed=if(changeCompletion)completed else set.completed,
                startedAt=if(changeCompletion&&completed)set.startedAt?:previousCompletedAt?:now else set.startedAt,
                completedAt=when {
                    !changeCompletion -> set.completedAt
                    workout.completed -> set.completedAt
                    completed -> now
                    else -> null
                },
                groupTimeSeconds=if(set.id==canonical.id) {
                    if(changeCompletion)recordedGroupTime else set.groupTimeSeconds
                } else null,
                perSideWeight=exercise?.perSideWeight?:set.perSideWeight
            )
            dao.updateSet(saved)
        }
        members.forEach{recomputeWorkoutSummaryForSet(it.id)}
        validationError
    }
    suspend fun updateSet(item:TrainingSetEntity)=setWriteMutex.withLock{
        require((item.weightKg?:0.0) in 0.0..2000.0);require((item.reps?:0) in 0..1000)
        require(item.rir==null||item.rir in 0.0..10.0);require(item.rpe==null||item.rpe in 0.0..10.0)
        val exercise=dao.workoutExercise(item.workoutExerciseId)?.exerciseId?.let{dao.exercise(it)}
        val current=dao.trainingSet(item.id)
        dao.updateSet(item.copy(
            startedAt=item.startedAt?:current?.startedAt,
            completedAt=current?.completedAt,
            groupTimeSeconds=current?.groupTimeSeconds,
            perSideWeight=exercise?.perSideWeight?:item.perSideWeight,
            weightKg=if(exercise?.bodyweight==true)null else item.weightKg,
            extraLoadKg=if(exercise?.bodyweight==true)null else if(exercise?.weightedExercise==true)item.weightKg else null
        ))
        recomputeWorkoutSummaryForSet(item.workoutExerciseId)
    }
    suspend fun deleteSet(id:Long):TrainingSetEntity?=db.withTransaction { val item=dao.trainingSet(id)?:return@withTransaction null;deletedRoundCache[id]=dao.setRoundsOnce(id);dao.deleteSet(item);dao.compactSetIndices(item.workoutExerciseId,item.setIndex);recomputeWorkoutSummaryForSet(item.workoutExerciseId);item }
    suspend fun restoreSet(item:TrainingSetEntity)=db.withTransaction { dao.expandSetIndices(item.workoutExerciseId,item.setIndex);dao.insertSet(item);deletedRoundCache.remove(item.id).orEmpty().forEach{dao.insertSetRound(it)};recomputeWorkoutSummaryForSet(item.workoutExerciseId) }
    suspend fun markSetCompleted(id:Long,completed:Boolean,now:Long=System.currentTimeMillis())=db.withTransaction {
        val item=requireNotNull(dao.trainingSet(id))
        val currentExercise=requireNotNull(dao.workoutExercise(item.workoutExerciseId))
        val workout=requireNotNull(dao.workout(currentExercise.workoutId))
        if(workout.completed) {
            dao.updateSet(item.copy(completed=completed))
            recomputeWorkoutSummaryForSet(item.workoutExerciseId)
            return@withTransaction
        }
        val workoutExercises=dao.workoutExercisesOnce(currentExercise.workoutId)
        val currentPosition=workoutExercises.indexOfFirst{it.id==currentExercise.id}
        val previous=if(currentExercise.supersetGroupId==null) {
            if(item.setIndex>1)dao.setsOnce(item.workoutExerciseId).firstOrNull{it.setIndex==item.setIndex-1}
            else workoutExercises.getOrNull(currentPosition-1)?.let{dao.setsOnce(it.id).lastOrNull()}
        } else {
            val members=workoutExercises.filter{it.supersetGroupId==currentExercise.supersetGroupId}
            val isLastMember=members.lastOrNull()?.id==currentExercise.id
            if(isLastMember&&item.setIndex>1)members.lastOrNull()?.let{last->dao.setsOnce(last.id).firstOrNull{it.setIndex==item.setIndex-1}} else null
        }
        val groupTime=when {
            !completed -> item.groupTimeSeconds
            item.groupTimeSeconds!=null -> item.groupTimeSeconds
            previous?.completedAt!=null -> ((now-previous.completedAt)/1000L).coerceIn(0,3600).toInt()
            else -> null
        }
        dao.updateSet(item.copy(completed=completed,startedAt=if(completed)item.startedAt?:previous?.completedAt?:now else item.startedAt,completedAt=if(completed)now else null,groupTimeSeconds=groupTime))
        recomputeWorkoutSummaryForSet(item.workoutExerciseId)
    }
    suspend fun markSetStarted(id:Long,now:Long=System.currentTimeMillis())=setWriteMutex.withLock {
        val item=dao.trainingSet(id)?:return@withLock
        val workoutExercise=dao.workoutExercise(item.workoutExerciseId)?:return@withLock
        if(dao.workout(workoutExercise.workoutId)?.completed==true)return@withLock
        if(item.startedAt==null)dao.updateSet(item.copy(startedAt=now))
    }
    suspend fun addSetRound(setId:Long,copyParent:Boolean=false):Long=db.withTransaction {
        val set=requireNotNull(dao.trainingSet(setId))
        val rows=dao.setRoundsOnce(setId)
        val exercise=dao.workoutExercise(set.workoutExerciseId)?.exerciseId?.let{dao.exercise(it)}
        val previous=rows.lastOrNull()
        val id=dao.insertSetRound(TrainingSetRoundEntity(
            trainingSetId=setId,roundIndex=rows.size+1,
            weightKg=if(exercise?.bodyweight==true)null else previous?.weightKg?:set.weightKg.takeIf{copyParent},
            reps=previous?.reps?:set.reps.takeIf{copyParent}
        ))
        recomputeWorkoutSummaryForSet(set.workoutExerciseId)
        id
    }
    suspend fun updateSetRound(item:TrainingSetRoundEntity)=db.withTransaction {
        require((item.weightKg?:0.0) in 0.0..2000.0)
        require((item.reps?:0) in 0..1000)
        val set=dao.trainingSet(item.trainingSetId)
        val exercise=set?.let{dao.workoutExercise(it.workoutExerciseId)}?.exerciseId?.let{dao.exercise(it)}
        val saved=item.copy(weightKg=if(exercise?.bodyweight==true)null else item.weightKg)
        dao.updateSetRound(saved)
        set?.let{
            if(item.roundIndex==1)dao.updateSet(it.copy(weightKg=saved.weightKg,reps=saved.reps))
            recomputeWorkoutSummaryForSet(it.workoutExerciseId)
        }
    }
    suspend fun deleteSetRound(item:TrainingSetRoundEntity)=db.withTransaction {
        dao.deleteSetRound(item)
        dao.parkRoundIndices(item.trainingSetId,item.roundIndex+1)
        dao.compactParkedRoundIndices(item.trainingSetId)
        dao.trainingSet(item.trainingSetId)?.let{recomputeWorkoutSummaryForSet(it.workoutExerciseId)}
    }
    suspend fun restoreSetRound(item:TrainingSetRoundEntity)=db.withTransaction {
        dao.parkRoundIndices(item.trainingSetId,item.roundIndex)
        dao.restoreParkedRoundIndices(item.trainingSetId)
        dao.insertSetRound(item)
        dao.trainingSet(item.trainingSetId)?.let{recomputeWorkoutSummaryForSet(it.workoutExerciseId)}
    }
    suspend fun duplicateWorkout(sourceId:Long,targetDay:Long):Long=db.withTransaction {
        val src=requireNotNull(dao.workout(sourceId))
        val newId=dao.insertWorkout(src.copy(id=0,dateEpochDay=targetDay,startedAt=System.currentTimeMillis(),endedAt=null,durationSeconds=0,completed=false,editing=false))
        dao.workoutExercisesOnce(sourceId).forEach { oldEx->
            val exId=dao.insertWorkoutExercise(oldEx.copy(id=0,workoutId=newId))
            dao.setsOnce(oldEx.id).forEach{oldSet->
                val setId=dao.insertSet(oldSet.copy(id=0,workoutExerciseId=exId,completed=false,groupTimeSeconds=null,startedAt=null,completedAt=null,rir=null,rpe=null,restSeconds=0))
                dao.setRoundsOnce(oldSet.id).forEach{dao.insertSetRound(it.copy(id=0,trainingSetId=setId))}
            }
        }
        newId
    }
    suspend fun beginWorkoutEdit(id:Long)=db.withTransaction {
        val w=requireNotNull(dao.workout(id))
        require(w.completed)
        dao.updateWorkout(w.copy(editing=true))
    }
    suspend fun saveWorkoutEdit(id:Long)=db.withTransaction {
        val w=requireNotNull(dao.workout(id))
        dao.updateWorkout(w.copy(editing=false))
        recomputeTrainingSummary(w.dateEpochDay)
    }
    suspend fun deleteWorkout(id:Long):WorkoutSnapshot=db.withTransaction {
        val w=requireNotNull(dao.workout(id))
        val exercises=dao.workoutExercisesOnce(id)
        val sets=exercises.flatMap{dao.setsOnce(it.id)}
        val snapshot=WorkoutSnapshot(w,exercises,sets,sets.flatMap{dao.setRoundsOnce(it.id)})
        dao.deleteWorkout(w)
        recomputeTrainingSummary(w.dateEpochDay)
        snapshot
    }
    suspend fun restoreWorkout(snapshot:WorkoutSnapshot)=db.withTransaction {
        dao.insertWorkout(snapshot.workout)
        snapshot.exercises.forEach{dao.insertWorkoutExercise(it)}
        snapshot.sets.forEach{dao.insertSet(it)}
        snapshot.rounds.forEach{dao.insertSetRound(it)}
        recomputeTrainingSummary(snapshot.workout.dateEpochDay)
    }
    suspend fun finishWorkout(id:Long)=db.withTransaction {
        val w=requireNotNull(dao.workout(id))
        val now=System.currentTimeMillis()
        dao.updateWorkout(w.copy(endedAt=now,durationSeconds=((now-w.startedAt)/1000).coerceAtLeast(0),completed=true,editing=false))
        recomputeTrainingSummary(w.dateEpochDay)
    }
    suspend fun applyTrainingTemplate(templateId:Long,day:Long):Long=db.withTransaction { val t=requireNotNull(dao.trainingTemplatesOnce().firstOrNull{it.id==templateId});val wid=startWorkout(t.name,t.bodyParts,day);dao.trainingTemplateExercises(t.id).forEach{ti->val weid=dao.insertWorkoutExercise(WorkoutExerciseEntity(workoutId=wid,exerciseId=ti.exerciseId,orderIndex=ti.orderIndex,exerciseNameSnapshot=ti.exerciseNameSnapshot,muscleSnapshot=ti.muscleSnapshot,recordTypeSnapshot=ti.recordTypeSnapshot,supersetGroupId=ti.supersetGroupId));val exercise=ti.exerciseId?.let{dao.exercise(it)};val bodySnapshot=if(exercise?.weightedExercise==true&&!exercise.bodyweight)dao.latestBodyOnce()?.weightKg else null;repeat(ti.defaultSets.coerceIn(1,20)){i->dao.insertSet(TrainingSetEntity(workoutExerciseId=weid,setIndex=i+1,setType=if(ti.supersetGroupId!=null)"超级组" else "正式组",weightKg=ti.defaultWeightKg.takeUnless{exercise?.bodyweight==true},reps=ti.defaultReps,rir=null,restSeconds=0,groupTimeSeconds=null,bodyweightSnapshotKg=bodySnapshot))}};wid }
    suspend fun saveWorkoutAsTemplate(workoutId:Long,name:String):Long=db.withTransaction { val id=dao.insertTrainingTemplate(TrainingTemplateEntity(name=name.ifBlank{"训练模板"},bodyParts=dao.workout(workoutId)?.bodyParts?:"",payload=""));val items=dao.workoutExercisesOnce(workoutId).map{we->val sets=dao.setsOnce(we.id);TrainingTemplateExerciseEntity(templateId=id,exerciseId=we.exerciseId,orderIndex=we.orderIndex,exerciseNameSnapshot=we.exerciseNameSnapshot,muscleSnapshot=we.muscleSnapshot,recordTypeSnapshot=we.recordTypeSnapshot,defaultSets=sets.size.coerceAtLeast(1),defaultWeightKg=sets.firstOrNull()?.weightKg,defaultReps=sets.firstOrNull()?.reps,defaultRir=null,supersetGroupId=we.supersetGroupId)};if(items.isNotEmpty())dao.insertTrainingTemplateExercises(items);id }
    suspend fun duplicateTrainingTemplate(id:Long):Long=db.withTransaction { val t=requireNotNull(dao.trainingTemplate(id));val newId=dao.insertTrainingTemplate(t.copy(id=0,name="${t.name}（副本）",builtIn=false,deleted=false));val items=dao.trainingTemplateExercises(id).map{it.copy(id=0,templateId=newId)};if(items.isNotEmpty())dao.insertTrainingTemplateExercises(items);newId }
    suspend fun addExerciseToTrainingTemplate(templateId:Long,exerciseId:String):Long=db.withTransaction { val exercise=requireNotNull(dao.exercise(exerciseId));val order=dao.trainingTemplateExercises(templateId).size;dao.insertTrainingTemplateExercise(TrainingTemplateExerciseEntity(templateId=templateId,exerciseId=exercise.id,orderIndex=order,exerciseNameSnapshot=exercise.name,muscleSnapshot=exercise.primaryMuscle,recordTypeSnapshot=exercise.recordType)) }
    suspend fun moveTrainingTemplateExercise(item:TrainingTemplateExerciseEntity,direction:Int)=db.withTransaction { val rows=dao.trainingTemplateExercises(item.templateId);val index=rows.indexOfFirst{it.id==item.id};val otherIndex=(index+direction).coerceIn(0,rows.lastIndex);if(index>=0&&index!=otherIndex){val other=rows[otherIndex];dao.updateTrainingTemplateExercise(item.copy(orderIndex=other.orderIndex));dao.updateTrainingTemplateExercise(other.copy(orderIndex=item.orderIndex))} }
    suspend fun toggleSuperset(item:WorkoutExerciseEntity)=db.withTransaction {
        val rows=dao.workoutExercisesOnce(item.workoutId)
        if(item.supersetGroupId!=null) {
            dao.updateWorkoutExercise(item.copy(supersetGroupId=null))
            val remaining=rows.filter{it.id!=item.id&&it.supersetGroupId==item.supersetGroupId}
            if(remaining.size==1)dao.updateWorkoutExercise(remaining.single().copy(supersetGroupId=null))
        } else {
            val next=rows.firstOrNull{it.orderIndex==item.orderIndex+1}?:return@withTransaction
            val group=next.supersetGroupId?:UUID.randomUUID().toString()
            dao.updateWorkoutExercise(item.copy(supersetGroupId=group))
            dao.updateWorkoutExercise(next.copy(supersetGroupId=group))
            alignSupersetRounds(item.workoutId,group)
        }
    }
    suspend fun extendSuperset(item:WorkoutExerciseEntity)=db.withTransaction {
        val group=item.supersetGroupId?:return@withTransaction
        val rows=dao.workoutExercisesOnce(item.workoutId)
        val next=rows.firstOrNull{it.orderIndex==item.orderIndex+1}?:return@withTransaction
        val oldGroup=next.supersetGroupId
        dao.updateWorkoutExercise(next.copy(supersetGroupId=group))
        alignSupersetRounds(item.workoutId,group)
        if(oldGroup!=null&&oldGroup!=group) {
            val remaining=rows.filter{it.id!=next.id&&it.supersetGroupId==oldGroup}
            if(remaining.size==1)dao.updateWorkoutExercise(remaining.single().copy(supersetGroupId=null))
        }
    }
    suspend fun clearSuperset(workoutId:Long,groupId:String)=db.withTransaction {
        dao.workoutExercisesOnce(workoutId)
            .filter{it.supersetGroupId==groupId}
            .forEach{dao.updateWorkoutExercise(it.copy(supersetGroupId=null))}
    }

    suspend fun addFood(day:Long,meal:String,food:FoodIngredientEntity,grams:Double,notes:String=""):Long=db.withTransaction { require(grams in 0.1..100000.0);val n=NutritionCalculations.forWeight(Nutrition(food.kcal100,food.protein100,food.carbs100,food.fat100,food.fiber100,food.sodium100),grams);val id=dao.insertFoodEntry(FoodEntryEntity(dateEpochDay=day,meal=meal,foodId=food.id,foodNameSnapshot=food.name,stateSnapshot=food.state,grams=grams,kcal100Snapshot=food.kcal100,protein100Snapshot=food.protein100,carbs100Snapshot=food.carbs100,fat100Snapshot=food.fat100,fiber100Snapshot=food.fiber100,sodium100Snapshot=food.sodium100,actualKcal=n.kcal,actualProtein=n.protein,actualCarbs=n.carbs,actualFat=n.fat,actualFiber=n.fiber,actualSodium=n.sodium,notes=notes,sortIndex=dao.foodEntriesOnce(day).size));dao.updateFood(food.copy(usageCount=food.usageCount+1,lastUsedAt=System.currentTimeMillis()));recomputeNutritionSummary(day);id }
    suspend fun copyFoodDay(source:Long,target:Long,mode:CopyMode):FoodCopyUndo?=db.withTransaction { val undo=if(mode==CopyMode.REPLACE)FoodCopyUndo(target,null,dao.foodEntriesOnce(target)) else null;if(mode==CopyMode.REPLACE)dao.deleteFoodDay(target);dao.copyFoodDay(source,target);recomputeNutritionSummary(target);undo }
    suspend fun copyFoodMeal(source:Long,target:Long,meal:String,mode:CopyMode):FoodCopyUndo?=db.withTransaction { val undo=if(mode==CopyMode.REPLACE)FoodCopyUndo(target,meal,dao.foodEntriesOnce(target).filter{it.meal==meal}) else null;if(mode==CopyMode.REPLACE)dao.deleteFoodMeal(target,meal);dao.copyFoodMeal(source,target,meal);recomputeNutritionSummary(target);undo }
    suspend fun undoFoodCopy(undo:FoodCopyUndo)=db.withTransaction { if(undo.meal==null)dao.deleteFoodDay(undo.targetDay)else dao.deleteFoodMeal(undo.targetDay,undo.meal);undo.previousEntries.forEach{dao.insertFoodEntry(it)};recomputeNutritionSummary(undo.targetDay) }
    suspend fun applyMealTemplate(templateId:Long,targetDay:Long,mode:CopyMode)=db.withTransaction { if(mode==CopyMode.REPLACE)dao.deleteFoodDay(targetDay);dao.mealTemplateItems(templateId).forEach{it->val n=NutritionCalculations.forWeight(Nutrition(it.kcal100Snapshot,it.protein100Snapshot,it.carbs100Snapshot,it.fat100Snapshot,it.fiber100Snapshot,it.sodium100Snapshot),it.grams);dao.insertFoodEntry(FoodEntryEntity(dateEpochDay=targetDay,meal=it.meal,foodId=it.foodId,foodNameSnapshot=it.foodNameSnapshot,stateSnapshot=it.stateSnapshot,grams=it.grams,kcal100Snapshot=it.kcal100Snapshot,protein100Snapshot=it.protein100Snapshot,carbs100Snapshot=it.carbs100Snapshot,fat100Snapshot=it.fat100Snapshot,fiber100Snapshot=it.fiber100Snapshot,sodium100Snapshot=it.sodium100Snapshot,actualKcal=n.kcal,actualProtein=n.protein,actualCarbs=n.carbs,actualFat=n.fat,actualFiber=n.fiber,actualSodium=n.sodium))};recomputeNutritionSummary(targetDay) }
    suspend fun saveDayAsMealTemplate(day:Long,name:String):Long=db.withTransaction { val id=dao.insertMealTemplate(MealTemplateEntity(name=name.ifBlank{"饮食模板"},payload=""));val items=dao.foodEntriesOnce(day).map{e->MealTemplateItemEntity(templateId=id,foodId=e.foodId,meal=e.meal,orderIndex=e.sortIndex,foodNameSnapshot=e.foodNameSnapshot,stateSnapshot=e.stateSnapshot,grams=e.grams,kcal100Snapshot=e.kcal100Snapshot,protein100Snapshot=e.protein100Snapshot,carbs100Snapshot=e.carbs100Snapshot,fat100Snapshot=e.fat100Snapshot,fiber100Snapshot=e.fiber100Snapshot,sodium100Snapshot=e.sodium100Snapshot)};if(items.isNotEmpty())dao.insertMealTemplateItems(items);id }
    suspend fun duplicateMealTemplate(id:Long):Long=db.withTransaction { val t=requireNotNull(dao.mealTemplate(id));val newId=dao.insertMealTemplate(t.copy(id=0,name="${t.name}（副本）",builtIn=false));val items=dao.mealTemplateItems(id).map{it.copy(id=0,templateId=newId)};if(items.isNotEmpty())dao.insertMealTemplateItems(items);newId }
    suspend fun addFoodToMealTemplate(templateId:Long,foodId:String,meal:String="未分类"):Long=db.withTransaction { val food=requireNotNull(dao.food(foodId));val order=dao.mealTemplateItems(templateId).size;dao.insertMealTemplateItem(MealTemplateItemEntity(templateId=templateId,foodId=food.id,meal=meal,orderIndex=order,foodNameSnapshot=food.name,stateSnapshot=food.state,grams=food.defaultGrams,kcal100Snapshot=food.kcal100,protein100Snapshot=food.protein100,carbs100Snapshot=food.carbs100,fat100Snapshot=food.fat100,fiber100Snapshot=food.fiber100,sodium100Snapshot=food.sodium100)) }
    suspend fun moveMealTemplateItem(item:MealTemplateItemEntity,direction:Int)=db.withTransaction { val rows=dao.mealTemplateItems(item.templateId);val index=rows.indexOfFirst{it.id==item.id};val otherIndex=(index+direction).coerceIn(0,rows.lastIndex);if(index>=0&&index!=otherIndex){val other=rows[otherIndex];dao.updateMealTemplateItem(item.copy(orderIndex=other.orderIndex));dao.updateMealTemplateItem(other.copy(orderIndex=item.orderIndex))} }
    suspend fun deleteFoodEntry(item:FoodEntryEntity){dao.deleteFoodEntry(item);recomputeNutritionSummary(item.dateEpochDay)}
    suspend fun renameMealCategory(option:LookupOptionEntity,newName:String)=db.withTransaction {
        val clean=newName.trim()
        require(clean.isNotBlank())
        if(clean==option.name)return@withTransaction
        dao.updateLookupOption(option.copy(name=clean))
        dao.renameFoodEntryMeal(option.name,clean)
        dao.renameMealTemplateItemMeal(option.name,clean)
    }
    suspend fun updateFoodEntryGrams(item:FoodEntryEntity,grams:Double){require(grams in 0.1..100000.0);val n=NutritionCalculations.forWeight(Nutrition(item.kcal100Snapshot,item.protein100Snapshot,item.carbs100Snapshot,item.fat100Snapshot,item.fiber100Snapshot,item.sodium100Snapshot),grams);dao.updateFoodEntry(item.copy(grams=grams,actualKcal=n.kcal,actualProtein=n.protein,actualCarbs=n.carbs,actualFat=n.fat,actualFiber=n.fiber,actualSodium=n.sodium,updatedAt=System.currentTimeMillis()));recomputeNutritionSummary(item.dateEpochDay)}

    suspend fun recomputeNutritionSummary(day:Long){ val x=dao.foodEntriesOnce(day);if(x.isEmpty())dao.deleteNutritionSummary(day)else dao.upsertNutritionSummary(DailyNutritionSummaryEntity(day,x.sumOf{it.actualKcal},x.sumOf{it.actualProtein},x.sumOf{it.actualCarbs},x.sumOf{it.actualFat},x.sumOf{it.actualFiber},x.mapNotNull{it.actualSodium}.takeIf{it.isNotEmpty()}?.sum())) }
    suspend fun recomputeTrainingSummary(day:Long){
        val ws=dao.allWorkouts(day,day)
        val wes=dao.allWorkoutExercises().filter{e->ws.any{it.id==e.workoutId}}
        val sets=dao.allSets().filter{s->wes.any{it.id==s.workoutExerciseId}}
        val rounds=dao.allSetRounds().groupBy{it.trainingSetId}
        if(ws.isEmpty())dao.deleteTrainingSummary(day)else dao.upsertTrainingSummary(DailyTrainingSummaryEntity(
            day,
            ws.size,
            ws.sumOf{it.durationSeconds},
            sets.count{TrainingCalculations.isEffectiveSet(it)},
            sets.filter{it.setType!="热身组"}.sumOf{s->rounds[s.id]?.takeIf{it.isNotEmpty()}?.sumOf{it.reps?:0}?:s.reps?:0},
            sets.sumOf{s->
                val rows=rounds[s.id].orEmpty()
                if(rows.isEmpty())TrainingCalculations.volume(s.weightKg?:0.0,s.reps?:0,s.perSideWeight,s.leftReps,s.rightReps)
                else rows.sumOf{TrainingCalculations.volume(it.weightKg?:0.0,it.reps?:0,s.perSideWeight)}
            }
        ))
    }
    private suspend fun recomputeWorkoutSummaryForSet(workoutExerciseId:Long){val we=dao.workoutExercise(workoutExerciseId)?:return;val w=dao.workout(we.workoutId)?:return;if(w.completed&&!w.editing)recomputeTrainingSummary(w.dateEpochDay)}
    suspend fun rebuildAllSummaries()=db.withTransaction{dao.clearTrainingSummaries();dao.clearNutritionSummaries();dao.workoutDays().forEach{recomputeTrainingSummary(it)};dao.foodDays().forEach{recomputeNutritionSummary(it)}}
    suspend fun clearAllData()=db.withTransaction{dao.clearWorkouts();dao.clearFoodEntries();dao.clearBodyRecords();dao.clearRecoveryRecords();dao.clearCustomTrainingTemplates();dao.clearCustomMealTemplates();dao.clearPhotos();dao.clearCustomExercises();dao.clearCustomFoods();dao.resetBuiltInExercises();dao.resetBuiltInFoods();dao.clearTrainingSummaries();dao.clearNutritionSummaries()}
}
