package com.fitlog.offline.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class NutritionTotal(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double)
data class LastExercisePerformance(val dateEpochDay:Long,val weightKg:Double?,val reps:Int?,val rir:Double?,val rpe:Double?)
data class LastExerciseSession(
    val dateEpochDay:Long,
    val setCount:Int,
    val totalReps:Int,
    val lastWeightKg:Double?,
    val lastRir:Double?,
    val bestOneRm:Double?
)
data class ExerciseHistoryBest(val maxWeightKg:Double?,val maxOneRm:Double?)
data class MuscleSetTotal(val muscle:String,val effectiveSets:Int,val volumeKg:Double)
data class DailyVolume(val dateEpochDay:Long,val volumeKg:Double,val effectiveSets:Int)
data class ExerciseOneRm(val name:String,val estimatedOneRm:Double)
data class WorkoutPartPerformance(
    val workoutId:Long,
    val dateEpochDay:Long,
    val name:String,
    val bodyParts:String,
    val workingSets:Int,
    val totalReps:Int,
    val volumeKg:Double,
    val formalDurationSeconds:Long?
)

@Dao
interface FitLogDao {
    @Query("SELECT COUNT(*) FROM exercises") suspend fun exerciseCount(): Int
    @Query("SELECT COUNT(*) FROM foods") suspend fun foodCount(): Int
    @Query("SELECT COUNT(*) FROM exercises WHERE builtIn=1") suspend fun builtInExerciseCount(): Int
    @Query("SELECT COUNT(*) FROM foods WHERE builtIn=1") suspend fun builtInFoodCount(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertExercises(items: List<ExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFoods(items: List<FoodIngredientEntity>)
    @Query("SELECT * FROM exercises WHERE deleted=0 AND (name LIKE '%'||:q||'%' OR aliases LIKE '%'||:q||'%' OR pinyin LIKE '%'||:q||'%' OR initials LIKE '%'||:q||'%') ORDER BY favorite DESC, usageCount DESC, name LIMIT :limit OFFSET :offset")
    suspend fun searchExercises(q: String, limit: Int = 50, offset: Int = 0): List<ExerciseEntity>
    @Query("SELECT * FROM foods WHERE deleted=0 AND (name LIKE '%'||:q||'%' OR aliases LIKE '%'||:q||'%' OR pinyin LIKE '%'||:q||'%' OR initials LIKE '%'||:q||'%') ORDER BY favorite DESC, usageCount DESC, name LIMIT :limit OFFSET :offset")
    suspend fun searchFoods(q: String, limit: Int = 50, offset: Int = 0): List<FoodIngredientEntity>
    @Update suspend fun updateExercise(item: ExerciseEntity)
    @Update suspend fun updateFood(item: FoodIngredientEntity)
    @Insert suspend fun insertExercise(item: ExerciseEntity)
    @Insert suspend fun insertFood(item: FoodIngredientEntity)
    @Query("UPDATE exercises SET deleted=:deleted, updatedAt=:now WHERE id=:id") suspend fun setExerciseDeleted(id: String, deleted: Boolean, now: Long = System.currentTimeMillis())
    @Query("UPDATE foods SET deleted=:deleted, updatedAt=:now WHERE id=:id") suspend fun setFoodDeleted(id: String, deleted: Boolean, now: Long = System.currentTimeMillis())
    @Query("SELECT * FROM exercises WHERE id=:id") suspend fun exercise(id:String):ExerciseEntity?
    @Query("SELECT * FROM foods WHERE id=:id") suspend fun food(id:String):FoodIngredientEntity?
    @Query("SELECT COUNT(*) FROM workout_exercises WHERE exerciseId=:id") suspend fun exerciseReferenceCount(id:String):Int
    @Query("SELECT COUNT(*) FROM food_entries WHERE foodId=:id") suspend fun foodReferenceCount(id:String):Int
    @Query("DELETE FROM exercises WHERE id=:id AND userCreated=1") suspend fun hardDeleteExercise(id:String):Int
    @Query("DELETE FROM foods WHERE id=:id AND userCreated=1") suspend fun hardDeleteFood(id:String):Int
    @Query("UPDATE exercises SET deleted=0 WHERE builtIn=1") suspend fun restoreBuiltInExercises()
    @Query("UPDATE foods SET deleted=0 WHERE builtIn=1") suspend fun restoreBuiltInFoods()
    @Query("SELECT * FROM exercises WHERE deleted=1 ORDER BY name") fun deletedExercises(): Flow<List<ExerciseEntity>>
    @Query("SELECT * FROM foods WHERE deleted=1 ORDER BY name") fun deletedFoods(): Flow<List<FoodIngredientEntity>>

    @Insert suspend fun insertWorkout(item: WorkoutEntity): Long
    @Update suspend fun updateWorkout(item: WorkoutEntity)
    @Delete suspend fun deleteWorkout(item: WorkoutEntity)
    @Query("SELECT * FROM workouts ORDER BY startedAt DESC LIMIT :limit") fun workouts(limit: Int = 100): Flow<List<WorkoutEntity>>
    @Query("SELECT * FROM workouts WHERE completed=0 OR editing=1 ORDER BY editing DESC, startedAt DESC LIMIT 1") suspend fun activeWorkout(): WorkoutEntity?
    @Query("SELECT * FROM workouts WHERE id=:id") suspend fun workout(id:Long):WorkoutEntity?
    @Insert suspend fun insertWorkoutExercise(item: WorkoutExerciseEntity): Long
    @Update suspend fun updateWorkoutExercise(item:WorkoutExerciseEntity)
    @Query("SELECT * FROM workout_exercises WHERE workoutId=:workoutId ORDER BY orderIndex") fun workoutExercises(workoutId: Long): Flow<List<WorkoutExerciseEntity>>
    @Query("SELECT * FROM workout_exercises WHERE workoutId=:workoutId ORDER BY orderIndex") suspend fun workoutExercisesOnce(workoutId: Long): List<WorkoutExerciseEntity>
    @Query("SELECT * FROM workout_exercises WHERE id=:id") suspend fun workoutExercise(id:Long):WorkoutExerciseEntity?
    @Delete suspend fun deleteWorkoutExercise(item:WorkoutExerciseEntity)
    @Query("UPDATE workout_exercises SET orderIndex=orderIndex+1 WHERE workoutId=:workoutId AND orderIndex>=:fromIndex") suspend fun expandWorkoutExerciseIndices(workoutId:Long,fromIndex:Int)
    @Query("UPDATE workout_exercises SET orderIndex=orderIndex-1 WHERE workoutId=:workoutId AND orderIndex>:deletedIndex") suspend fun compactWorkoutExerciseIndices(workoutId:Long,deletedIndex:Int)
    @Insert suspend fun insertSet(item: TrainingSetEntity): Long
    @Update suspend fun updateSet(item: TrainingSetEntity)
    @Delete suspend fun deleteSet(item: TrainingSetEntity)
    @Query("SELECT * FROM training_sets WHERE workoutExerciseId=:id ORDER BY setIndex") fun sets(id: Long): Flow<List<TrainingSetEntity>>
    @Query("SELECT * FROM training_sets WHERE workoutExerciseId=:id ORDER BY setIndex") suspend fun setsOnce(id: Long): List<TrainingSetEntity>
    @Query("SELECT * FROM training_sets WHERE workoutExerciseId IN (:ids) ORDER BY workoutExerciseId,setIndex") fun setsForExercises(ids:List<Long>):Flow<List<TrainingSetEntity>>
    @Query("SELECT * FROM training_sets WHERE id=:id") suspend fun trainingSet(id:Long):TrainingSetEntity?
    @Insert suspend fun insertSetRound(item:TrainingSetRoundEntity):Long
    @Update suspend fun updateSetRound(item:TrainingSetRoundEntity)
    @Delete suspend fun deleteSetRound(item:TrainingSetRoundEntity)
    @Query("SELECT * FROM training_set_rounds WHERE trainingSetId=:setId ORDER BY roundIndex") fun setRounds(setId:Long):Flow<List<TrainingSetRoundEntity>>
    @Query("SELECT * FROM training_set_rounds WHERE trainingSetId=:setId ORDER BY roundIndex") suspend fun setRoundsOnce(setId:Long):List<TrainingSetRoundEntity>
    @Query("UPDATE training_set_rounds SET roundIndex=roundIndex-1 WHERE trainingSetId=:setId AND roundIndex>:deletedIndex") suspend fun compactRoundIndices(setId:Long,deletedIndex:Int)
    @Query("UPDATE training_set_rounds SET roundIndex=-roundIndex WHERE trainingSetId=:setId AND roundIndex>=:fromIndex") suspend fun parkRoundIndices(setId:Long,fromIndex:Int)
    @Query("UPDATE training_set_rounds SET roundIndex=-roundIndex+1 WHERE trainingSetId=:setId AND roundIndex<0") suspend fun restoreParkedRoundIndices(setId:Long)
    @Query("UPDATE training_set_rounds SET roundIndex=-roundIndex-1 WHERE trainingSetId=:setId AND roundIndex<0") suspend fun compactParkedRoundIndices(setId:Long)
    @Query("SELECT w.dateEpochDay,COALESCE(r.weightKg,s.weightKg) weightKg,COALESCE(r.reps,s.reps) reps,s.rir,s.rpe FROM training_sets s LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id JOIN workout_exercises we ON we.id=s.workoutExerciseId JOIN workouts w ON w.id=we.workoutId WHERE we.exerciseId=:exerciseId AND w.completed=1 AND s.completed=1 ORDER BY w.dateEpochDay DESC,s.setIndex DESC,COALESCE(r.roundIndex,1) DESC LIMIT 1") suspend fun lastPerformance(exerciseId:String):LastExercisePerformance?
    @Query("""
        SELECT w.dateEpochDay AS dateEpochDay,
               COUNT(DISTINCT s.id) AS setCount,
               CAST(COALESCE(SUM(COALESCE(r.reps,s.reps)),0) AS INTEGER) AS totalReps,
               (SELECT COALESCE(r2.weightKg,s2.weightKg) FROM training_sets s2
                 LEFT JOIN training_set_rounds r2 ON r2.trainingSetId=s2.id
                 JOIN workout_exercises we2 ON we2.id=s2.workoutExerciseId
                 WHERE we2.workoutId=w.id AND we2.exerciseId=:exerciseId AND s2.completed=1
                 ORDER BY we2.orderIndex DESC,s2.setIndex DESC,COALESCE(r2.roundIndex,1) DESC LIMIT 1) AS lastWeightKg,
               (SELECT s3.rir FROM training_sets s3
                JOIN workout_exercises we3 ON we3.id=s3.workoutExerciseId
                WHERE we3.workoutId=w.id AND we3.exerciseId=:exerciseId AND s3.completed=1
                ORDER BY we3.orderIndex DESC,s3.setIndex DESC LIMIT 1) AS lastRir,
               MAX(CASE WHEN COALESCE(r.reps,s.reps)=1 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL THEN COALESCE(r.weightKg,s.weightKg)
                        WHEN COALESCE(r.reps,s.reps) BETWEEN 2 AND 10 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL
                        THEN ((COALESCE(r.weightKg,s.weightKg)*(1.0+COALESCE(r.reps,s.reps)/30.0))+(COALESCE(r.weightKg,s.weightKg)*36.0/(37.0-COALESCE(r.reps,s.reps))))/2.0
                        WHEN COALESCE(r.reps,s.reps) BETWEEN 11 AND 15 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL
                        THEN COALESCE(r.weightKg,s.weightKg)*(1.0+COALESCE(r.reps,s.reps)/30.0) END) AS bestOneRm
        FROM workouts w
        JOIN workout_exercises we ON we.workoutId=w.id
        JOIN training_sets s ON s.workoutExerciseId=we.id
        LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id
        WHERE w.id=(SELECT w2.id FROM workouts w2
                    JOIN workout_exercises we4 ON we4.workoutId=w2.id
                    JOIN training_sets s4 ON s4.workoutExerciseId=we4.id
                    WHERE we4.exerciseId=:exerciseId AND w2.completed=1 AND s4.completed=1
                    ORDER BY w2.dateEpochDay DESC,w2.startedAt DESC LIMIT 1)
          AND we.exerciseId=:exerciseId AND s.completed=1
        GROUP BY w.id
    """)
    suspend fun lastExerciseSession(exerciseId:String):LastExerciseSession?
    @Query("""
        SELECT MAX(COALESCE(r.weightKg,s.weightKg)) AS maxWeightKg,
               MAX(CASE WHEN COALESCE(r.reps,s.reps)=1 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL THEN COALESCE(r.weightKg,s.weightKg)
                        WHEN COALESCE(r.reps,s.reps) BETWEEN 2 AND 10 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL
                        THEN ((COALESCE(r.weightKg,s.weightKg)*(1.0+COALESCE(r.reps,s.reps)/30.0))+(COALESCE(r.weightKg,s.weightKg)*36.0/(37.0-COALESCE(r.reps,s.reps))))/2.0
                        WHEN COALESCE(r.reps,s.reps) BETWEEN 11 AND 15 AND COALESCE(r.weightKg,s.weightKg) IS NOT NULL
                        THEN COALESCE(r.weightKg,s.weightKg)*(1.0+COALESCE(r.reps,s.reps)/30.0) END) AS maxOneRm
        FROM training_sets s
        LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id
        JOIN workout_exercises we ON we.id=s.workoutExerciseId
        JOIN workouts w ON w.id=we.workoutId
        WHERE we.exerciseId=:exerciseId AND w.completed=1 AND s.completed=1
    """)
    suspend fun exerciseHistoryBest(exerciseId:String):ExerciseHistoryBest
    @Query("UPDATE training_sets SET setIndex=setIndex-1 WHERE workoutExerciseId=:exerciseId AND setIndex>:deletedIndex") suspend fun compactSetIndices(exerciseId:Long,deletedIndex:Int)
    @Query("UPDATE training_sets SET setIndex=setIndex+1 WHERE workoutExerciseId=:exerciseId AND setIndex>=:fromIndex") suspend fun expandSetIndices(exerciseId:Long,fromIndex:Int)

    @Insert suspend fun insertFoodEntry(item: FoodEntryEntity): Long
    @Update suspend fun updateFoodEntry(item: FoodEntryEntity)
    @Delete suspend fun deleteFoodEntry(item: FoodEntryEntity)
    @Query("SELECT * FROM food_entries WHERE dateEpochDay=:day ORDER BY meal, sortIndex, id") fun foodEntries(day: Long): Flow<List<FoodEntryEntity>>
    @Query("SELECT * FROM food_entries WHERE dateEpochDay=:day ORDER BY meal, sortIndex, id") suspend fun foodEntriesOnce(day: Long): List<FoodEntryEntity>
    @Query("DELETE FROM food_entries WHERE dateEpochDay=:day") suspend fun deleteFoodDay(day:Long)
    @Query("DELETE FROM food_entries WHERE dateEpochDay=:day AND meal=:meal") suspend fun deleteFoodMeal(day:Long,meal:String)
    @Query("UPDATE food_entries SET meal=:newName, updatedAt=:now WHERE meal=:oldName") suspend fun renameFoodEntryMeal(oldName:String,newName:String,now:Long=System.currentTimeMillis())
    @Query("UPDATE meal_template_items SET meal=:newName WHERE meal=:oldName") suspend fun renameMealTemplateItemMeal(oldName:String,newName:String)
    @Query("SELECT COALESCE(SUM(actualKcal),0) kcal, COALESCE(SUM(actualProtein),0) protein, COALESCE(SUM(actualCarbs),0) carbs, COALESCE(SUM(actualFat),0) fat, COALESCE(SUM(actualFiber),0) fiber FROM food_entries WHERE dateEpochDay=:day") fun nutritionTotal(day: Long): Flow<NutritionTotal>
    @Query("INSERT INTO food_entries(dateEpochDay,meal,foodId,foodNameSnapshot,stateSnapshot,grams,unit,kcal100Snapshot,protein100Snapshot,carbs100Snapshot,fat100Snapshot,fiber100Snapshot,sodium100Snapshot,actualKcal,actualProtein,actualCarbs,actualFat,actualFiber,actualSodium,notes,sortIndex,createdAt,updatedAt) SELECT :targetDay,meal,foodId,foodNameSnapshot,stateSnapshot,grams,unit,kcal100Snapshot,protein100Snapshot,carbs100Snapshot,fat100Snapshot,fiber100Snapshot,sodium100Snapshot,actualKcal,actualProtein,actualCarbs,actualFat,actualFiber,actualSodium,notes,sortIndex,:now,:now FROM food_entries WHERE dateEpochDay=:sourceDay")
    suspend fun copyFoodDay(sourceDay: Long, targetDay: Long, now: Long = System.currentTimeMillis())
    @Query("INSERT INTO food_entries(dateEpochDay,meal,foodId,foodNameSnapshot,stateSnapshot,grams,unit,kcal100Snapshot,protein100Snapshot,carbs100Snapshot,fat100Snapshot,fiber100Snapshot,sodium100Snapshot,actualKcal,actualProtein,actualCarbs,actualFat,actualFiber,actualSodium,notes,sortIndex,createdAt,updatedAt) SELECT :targetDay,:meal,foodId,foodNameSnapshot,stateSnapshot,grams,unit,kcal100Snapshot,protein100Snapshot,carbs100Snapshot,fat100Snapshot,fiber100Snapshot,sodium100Snapshot,actualKcal,actualProtein,actualCarbs,actualFat,actualFiber,actualSodium,notes,sortIndex,:now,:now FROM food_entries WHERE dateEpochDay=:sourceDay AND meal=:meal")
    suspend fun copyFoodMeal(sourceDay:Long,targetDay:Long,meal:String,now:Long=System.currentTimeMillis())

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertBody(item: BodyRecordEntity): Long
    @Query("SELECT * FROM body_records ORDER BY dateEpochDay DESC") fun bodyRecords(): Flow<List<BodyRecordEntity>>
    @Query("SELECT * FROM body_records WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") fun bodyRecordsRange(from:Long,to:Long):Flow<List<BodyRecordEntity>>
    @Query("SELECT * FROM body_records ORDER BY dateEpochDay DESC LIMIT 1") fun latestBody(): Flow<BodyRecordEntity?>
    @Query("SELECT * FROM body_records ORDER BY dateEpochDay DESC LIMIT 1") suspend fun latestBodyOnce():BodyRecordEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertRecovery(item: RecoveryRecordEntity): Long
    @Query("SELECT * FROM recovery_records ORDER BY dateEpochDay DESC") fun recoveryRecords(): Flow<List<RecoveryRecordEntity>>

    @Insert suspend fun insertTrainingTemplate(item: TrainingTemplateEntity): Long
    @Query("SELECT * FROM training_templates WHERE deleted=0 ORDER BY name") fun trainingTemplates(): Flow<List<TrainingTemplateEntity>>
    @Query("SELECT * FROM training_templates WHERE deleted=0 ORDER BY name") suspend fun trainingTemplatesOnce(): List<TrainingTemplateEntity>
    @Query("SELECT * FROM training_templates ORDER BY name") suspend fun allTrainingTemplatesOnce(): List<TrainingTemplateEntity>
    @Delete suspend fun deleteTrainingTemplate(item: TrainingTemplateEntity)
    @Query("UPDATE training_templates SET deleted=:deleted WHERE id=:id") suspend fun setTrainingTemplateDeleted(id:Long,deleted:Boolean)
    @Update suspend fun updateTrainingTemplate(item:TrainingTemplateEntity)
    @Query("SELECT * FROM training_templates WHERE id=:id") suspend fun trainingTemplate(id:Long):TrainingTemplateEntity?
    @Insert suspend fun insertMealTemplate(item: MealTemplateEntity): Long
    @Query("SELECT * FROM meal_templates WHERE deleted=0 ORDER BY name") fun mealTemplates(): Flow<List<MealTemplateEntity>>
    @Query("SELECT * FROM meal_templates WHERE deleted=0 ORDER BY name") suspend fun mealTemplatesOnce():List<MealTemplateEntity>
    @Query("SELECT * FROM meal_templates ORDER BY name") suspend fun allMealTemplatesOnce():List<MealTemplateEntity>
    @Delete suspend fun deleteMealTemplate(item: MealTemplateEntity)
    @Query("UPDATE meal_templates SET deleted=:deleted WHERE id=:id") suspend fun setMealTemplateDeleted(id:Long,deleted:Boolean)
    @Update suspend fun updateMealTemplate(item:MealTemplateEntity)
    @Query("SELECT * FROM meal_templates WHERE id=:id") suspend fun mealTemplate(id:Long):MealTemplateEntity?
    @Query("DELETE FROM training_template_exercises WHERE templateId=:id") suspend fun clearTrainingTemplateItems(id:Long)
    @Query("DELETE FROM meal_template_items WHERE templateId=:id") suspend fun clearMealTemplateItems(id:Long)
    @Query("DELETE FROM workouts") suspend fun clearWorkouts()
    @Query("DELETE FROM food_entries") suspend fun clearFoodEntries()
    @Query("DELETE FROM body_records") suspend fun clearBodyRecords()
    @Query("DELETE FROM recovery_records") suspend fun clearRecoveryRecords()
    @Query("DELETE FROM progress_photos") suspend fun clearPhotos()
    @Query("DELETE FROM training_templates") suspend fun clearTrainingTemplates()
    @Query("DELETE FROM meal_templates") suspend fun clearMealTemplates()
    @Query("DELETE FROM training_templates WHERE builtIn=0") suspend fun clearCustomTrainingTemplates()
    @Query("DELETE FROM meal_templates WHERE builtIn=0") suspend fun clearCustomMealTemplates()
    @Query("DELETE FROM exercises WHERE userCreated=1") suspend fun clearCustomExercises()
    @Query("DELETE FROM foods WHERE userCreated=1") suspend fun clearCustomFoods()
    @Query("UPDATE exercises SET deleted=0,favorite=0,usageCount=0,lastUsedAt=NULL WHERE builtIn=1") suspend fun resetBuiltInExercises()
    @Query("UPDATE foods SET deleted=0,favorite=0,usageCount=0,lastUsedAt=NULL WHERE builtIn=1") suspend fun resetBuiltInFoods()
    @Query("DELETE FROM daily_training_summaries") suspend fun clearTrainingSummaries()
    @Query("DELETE FROM daily_nutrition_summaries") suspend fun clearNutritionSummaries()
    @Query("SELECT DISTINCT dateEpochDay FROM workouts") suspend fun workoutDays():List<Long>
    @Query("SELECT DISTINCT dateEpochDay FROM food_entries") suspend fun foodDays():List<Long>
    @Query("SELECT COUNT(*) FROM workouts") suspend fun workoutCount(): Int
    @Query("SELECT COUNT(*) FROM food_entries") suspend fun foodEntryCount(): Int
    @Query("SELECT COUNT(*) FROM body_records") suspend fun bodyCount(): Int
    @Query("SELECT COUNT(*) FROM recovery_records") suspend fun recoveryCount():Int
    @Query("SELECT COUNT(*) FROM progress_photos") suspend fun photoCount():Int
    @Query("SELECT * FROM exercises ORDER BY name") suspend fun allExercises(): List<ExerciseEntity>
    @Query("SELECT * FROM foods ORDER BY name") suspend fun allFoods(): List<FoodIngredientEntity>
    @Query("SELECT * FROM workouts WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") suspend fun allWorkouts(from:Long,to:Long): List<WorkoutEntity>
    @Query("SELECT * FROM workout_exercises ORDER BY workoutId,orderIndex") suspend fun allWorkoutExercises(): List<WorkoutExerciseEntity>
    @Query("SELECT * FROM training_sets ORDER BY workoutExerciseId,setIndex") suspend fun allSets(): List<TrainingSetEntity>
    @Query("SELECT * FROM training_set_rounds ORDER BY trainingSetId,roundIndex") suspend fun allSetRounds():List<TrainingSetRoundEntity>
    @Query("SELECT * FROM food_entries WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay,meal,sortIndex") suspend fun allFoodEntries(from:Long,to:Long): List<FoodEntryEntity>
    @Query("SELECT * FROM body_records WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") suspend fun allBodyRecords(from:Long,to:Long): List<BodyRecordEntity>
    @Query("SELECT * FROM recovery_records WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") suspend fun allRecoveryRecords(from:Long,to:Long):List<RecoveryRecordEntity>
    @Insert suspend fun insertTrainingTemplateExercises(items:List<TrainingTemplateExerciseEntity>)
    @Insert suspend fun insertTrainingTemplateExercise(item:TrainingTemplateExerciseEntity):Long
    @Update suspend fun updateTrainingTemplateExercise(item:TrainingTemplateExerciseEntity)
    @Delete suspend fun deleteTrainingTemplateExercise(item:TrainingTemplateExerciseEntity)
    @Query("SELECT * FROM training_template_exercises WHERE templateId=:id ORDER BY orderIndex") suspend fun trainingTemplateExercises(id:Long):List<TrainingTemplateExerciseEntity>
    @Insert suspend fun insertMealTemplateItems(items:List<MealTemplateItemEntity>)
    @Insert suspend fun insertMealTemplateItem(item:MealTemplateItemEntity):Long
    @Update suspend fun updateMealTemplateItem(item:MealTemplateItemEntity)
    @Delete suspend fun deleteMealTemplateItem(item:MealTemplateItemEntity)
    @Query("SELECT * FROM meal_template_items WHERE templateId=:id ORDER BY orderIndex") suspend fun mealTemplateItems(id:Long):List<MealTemplateItemEntity>
    @Insert suspend fun insertPhoto(item:ProgressPhotoEntity):Long
    @Update suspend fun updatePhoto(item:ProgressPhotoEntity)
    @Delete suspend fun deletePhoto(item:ProgressPhotoEntity)
    @Query("SELECT * FROM progress_photos ORDER BY dateEpochDay DESC,createdAt DESC") fun photos():Flow<List<ProgressPhotoEntity>>
    @Query("SELECT * FROM progress_photos ORDER BY dateEpochDay DESC,createdAt DESC") suspend fun allPhotos():List<ProgressPhotoEntity>
    @Query("SELECT * FROM lookup_options WHERE type=:type AND deleted=0 ORDER BY orderIndex,name") fun lookupOptions(type:String):Flow<List<LookupOptionEntity>>
    @Query("SELECT * FROM lookup_options WHERE type=:type ORDER BY orderIndex,name") suspend fun lookupOptionsOnce(type:String):List<LookupOptionEntity>
    @Query("SELECT COUNT(*) FROM lookup_options WHERE type=:type") suspend fun lookupOptionCount(type:String):Int
    @Insert suspend fun insertLookupOption(item:LookupOptionEntity):Long
    @Insert suspend fun insertLookupOptions(items:List<LookupOptionEntity>)
    @Update suspend fun updateLookupOption(item:LookupOptionEntity)
    @Query("SELECT * FROM seed_markers WHERE `key`=:key") suspend fun seedMarker(key:String):SeedMarkerEntity?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun upsertSeedMarker(item:SeedMarkerEntity)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun upsertTrainingSummary(item:DailyTrainingSummaryEntity)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun upsertNutritionSummary(item:DailyNutritionSummaryEntity)
    @Query("SELECT * FROM daily_training_summaries WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") fun trainingSummaries(from:Long,to:Long):Flow<List<DailyTrainingSummaryEntity>>
    @Query("SELECT * FROM daily_nutrition_summaries WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") fun nutritionSummaries(from:Long,to:Long):Flow<List<DailyNutritionSummaryEntity>>
    @Query("SELECT * FROM daily_training_summaries WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") suspend fun allTrainingSummaries(from:Long,to:Long):List<DailyTrainingSummaryEntity>
    @Query("SELECT * FROM daily_nutrition_summaries WHERE dateEpochDay BETWEEN :from AND :to ORDER BY dateEpochDay") suspend fun allNutritionSummaries(from:Long,to:Long):List<DailyNutritionSummaryEntity>
    @Query("SELECT we.muscleSnapshot muscle, COUNT(DISTINCT CASE WHEN s.completed=1 AND s.setType!='热身组' AND (s.rir IS NULL OR s.rir<=3) THEN s.id END) effectiveSets, SUM(COALESCE(r.weightKg,s.weightKg,0)*COALESCE(r.reps,s.reps,0)*CASE WHEN s.perSideWeight=1 THEN 2 ELSE 1 END) volumeKg FROM training_sets s LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id JOIN workout_exercises we ON we.id=s.workoutExerciseId JOIN workouts w ON w.id=we.workoutId WHERE w.dateEpochDay BETWEEN :from AND :to GROUP BY we.muscleSnapshot ORDER BY effectiveSets DESC") fun muscleTotals(from:Long,to:Long):Flow<List<MuscleSetTotal>>
    @Query("SELECT w.dateEpochDay dateEpochDay, SUM(COALESCE(r.weightKg,s.weightKg,0)*COALESCE(r.reps,s.reps,0)*CASE WHEN s.perSideWeight=1 THEN 2 ELSE 1 END) volumeKg, COUNT(DISTINCT CASE WHEN s.completed=1 AND s.setType!='热身组' AND (s.rir IS NULL OR s.rir<=3) THEN s.id END) effectiveSets FROM training_sets s LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id JOIN workout_exercises we ON we.id=s.workoutExerciseId JOIN workouts w ON w.id=we.workoutId WHERE w.dateEpochDay BETWEEN :from AND :to GROUP BY w.dateEpochDay ORDER BY w.dateEpochDay") fun dailyVolumes(from:Long,to:Long):Flow<List<DailyVolume>>
    @Query("SELECT we.exerciseNameSnapshot name, MAX(CASE WHEN COALESCE(r.reps,s.reps,0)=1 THEN COALESCE(r.weightKg,s.weightKg,0) WHEN COALESCE(r.reps,s.reps,0) BETWEEN 2 AND 10 THEN ((COALESCE(r.weightKg,s.weightKg,0)*(1.0+COALESCE(r.reps,s.reps,0)/30.0))+(COALESCE(r.weightKg,s.weightKg,0)*36.0/(37.0-COALESCE(r.reps,s.reps,0))))/2.0 ELSE COALESCE(r.weightKg,s.weightKg,0)*(1.0+COALESCE(r.reps,s.reps,0)/30.0) END) estimatedOneRm FROM training_sets s LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id JOIN workout_exercises we ON we.id=s.workoutExerciseId JOIN workouts w ON w.id=we.workoutId WHERE w.dateEpochDay BETWEEN :from AND :to AND s.completed=1 AND COALESCE(r.reps,s.reps,0) BETWEEN 1 AND 15 GROUP BY we.exerciseNameSnapshot ORDER BY estimatedOneRm DESC LIMIT 10") fun bestOneRm(from:Long,to:Long):Flow<List<ExerciseOneRm>>
    @Query("""
        SELECT w.id workoutId,w.dateEpochDay dateEpochDay,w.name name,w.bodyParts bodyParts,
               COUNT(DISTINCT CASE WHEN s.completed=1 AND s.setType!='热身组' THEN s.id END) workingSets,
               CAST(COALESCE(SUM(CASE WHEN s.completed=1 THEN COALESCE(r.reps,s.reps,0) ELSE 0 END),0) AS INTEGER) totalReps,
               COALESCE(SUM(CASE WHEN s.completed=1 THEN COALESCE(r.weightKg,s.weightKg,0)*COALESCE(r.reps,s.reps,0)*CASE WHEN s.perSideWeight=1 THEN 2 ELSE 1 END ELSE 0 END),0) volumeKg,
               CASE WHEN w.endedAt IS NULL OR MIN(CASE WHEN s.completed=1 AND s.setType!='热身组' THEN s.startedAt END) IS NULL THEN NULL
                    ELSE CAST((w.endedAt-MIN(CASE WHEN s.completed=1 AND s.setType!='热身组' THEN s.startedAt END))/1000 AS INTEGER) END formalDurationSeconds
        FROM workouts w
        LEFT JOIN workout_exercises we ON we.workoutId=w.id
        LEFT JOIN training_sets s ON s.workoutExerciseId=we.id
        LEFT JOIN training_set_rounds r ON r.trainingSetId=s.id
        WHERE w.completed=1
        GROUP BY w.id
        ORDER BY w.dateEpochDay DESC,w.startedAt DESC
        LIMIT :limit
    """)
    fun recentWorkoutPerformances(limit:Int=200):Flow<List<WorkoutPartPerformance>>
    @Query("DELETE FROM daily_training_summaries WHERE dateEpochDay=:day") suspend fun deleteTrainingSummary(day:Long)
    @Query("DELETE FROM daily_nutrition_summaries WHERE dateEpochDay=:day") suspend fun deleteNutritionSummary(day:Long)
}
