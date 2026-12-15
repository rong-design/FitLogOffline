package com.fitlog.offline.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [ExerciseEntity::class, FoodIngredientEntity::class, WorkoutEntity::class, WorkoutExerciseEntity::class,
    TrainingSetEntity::class, FoodEntryEntity::class, BodyRecordEntity::class, RecoveryRecordEntity::class,
    TrainingTemplateEntity::class, MealTemplateEntity::class, TrainingTemplateExerciseEntity::class, MealTemplateItemEntity::class,
    ProgressPhotoEntity::class, DailyTrainingSummaryEntity::class, DailyNutritionSummaryEntity::class, LookupOptionEntity::class,
    TrainingSetRoundEntity::class, SeedMarkerEntity::class, WorkoutRuntimeEntity::class, SheetsLink::class, SheetsVersion::class, EditBaseline::class], version = 9, exportSchema = true)
abstract class FitLogDatabase : RoomDatabase() { abstract fun dao(): FitLogDao }
