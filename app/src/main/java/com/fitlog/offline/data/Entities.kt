package com.fitlog.offline.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "exercises", indices = [Index("name"), Index("pinyin"), Index("primaryMuscle"), Index("deleted")])
data class ExerciseEntity(
    @PrimaryKey val id: String, val name: String, val aliases: String = "", val pinyin: String = "", val initials: String = "",
    val primaryMuscle: String, val secondaryMuscles: String = "", val stabilizers: String = "", val equipment: String, val movementPattern: String,
    val difficulty: String = "中级", val compound: Boolean = false, val unilateral: Boolean = false, val bodyweight: Boolean = false,
    val extraLoadAllowed: Boolean = true, val recordType: String = "重量×次数", val weightUnit: String = "kg",
    val instructions: String = "", val techniqueTips: String = "", val commonMistakes: String = "", val safetyTips: String = "",
    val weightedExercise: Boolean = false, val perSideWeight: Boolean = false,
    val sourceType: String = "公开运动科学资料整理", val builtIn: Boolean = true, val userCreated: Boolean = false,
    val favorite: Boolean = false, val deleted: Boolean = false, val usageCount: Int = 0, val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "foods", indices = [Index("name"), Index("pinyin"), Index("category"), Index("deleted")])
data class FoodIngredientEntity(
    @PrimaryKey val id: String, val name: String, val aliases: String = "", val pinyin: String = "", val initials: String = "",
    val category: String, val subcategory: String = "", val state: String = "生", val unit: String = "g",
    val kcal100: Double, val protein100: Double, val carbs100: Double, val fat100: Double, val fiber100: Double,
    val sugar100: Double? = null, val sodium100: Double? = null, val potassium100: Double? = null, val calcium100: Double? = null,
    val iron100: Double? = null, val edibleRatio: Double = 1.0, val servingName: String = "100克", val servingGrams: Double = 100.0,
    val source: String, val confidence: String = "中", val estimated: Boolean = true, val builtIn: Boolean = true,
    val userCreated: Boolean = false, val favorite: Boolean = false, val deleted: Boolean = false, val defaultGrams: Double = 100.0,
    val usageCount: Int = 0, val lastUsedAt: Long? = null, val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "workouts", indices = [Index("dateEpochDay"), Index("completed")])
data class WorkoutEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val dateEpochDay: Long, val startedAt: Long, val endedAt: Long? = null,
    val durationSeconds: Long = 0, val bodyParts: String = "", val name: String = "力量训练", val notes: String = "", val readiness: Int? = null,
    val completed: Boolean = false, val editing: Boolean = false)

@Entity(tableName = "workout_exercises", foreignKeys = [ForeignKey(entity = WorkoutEntity::class, parentColumns = ["id"], childColumns = ["workoutId"], onDelete = ForeignKey.CASCADE)], indices = [Index("workoutId"), Index("exerciseId")])
data class WorkoutExerciseEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val workoutId: Long, val exerciseId: String?, val orderIndex: Int,
    val exerciseNameSnapshot: String, val muscleSnapshot: String, val recordTypeSnapshot: String, val supersetGroupId: String? = null,
    val bodyweightSnapshot:Boolean? = null, val weightedSnapshot:Boolean? = null, val perSideSnapshot:Boolean? = null)

@Entity(tableName = "training_sets", foreignKeys = [ForeignKey(entity = WorkoutExerciseEntity::class, parentColumns = ["id"], childColumns = ["workoutExerciseId"], onDelete = ForeignKey.CASCADE)], indices = [Index("workoutExerciseId")])
data class TrainingSetEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val workoutExerciseId: Long, val setIndex: Int, val setType: String = "正式组",
    val weightKg: Double? = null, val reps: Int? = null, val leftReps: Int? = null, val rightReps: Int? = null, val rir: Double? = null, val rpe: Double? = null,
    val completed: Boolean = false, val perSideWeight: Boolean = false, val separateSides: Boolean = false, val belt: Boolean = false, val protectiveGear: Boolean = false,
    val restSeconds: Int = 0, val groupTimeSeconds: Int? = null, val startedAt: Long? = null, val completedAt: Long? = null, val bodyweightSnapshotKg: Double? = null, val extraLoadKg: Double? = null, val assistanceKg: Double? = null, val notes: String = "",
    val completionElapsedMillis:Long? = null, val completionBootId:Long? = null, val completionSequence:Long? = null)

@Entity(
    tableName = "training_set_rounds",
    foreignKeys = [ForeignKey(entity = TrainingSetEntity::class, parentColumns = ["id"], childColumns = ["trainingSetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("trainingSetId"), Index(value = ["trainingSetId", "roundIndex"], unique = true)]
)
data class TrainingSetRoundEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trainingSetId: Long,
    val roundIndex: Int,
    val weightKg: Double? = null,
    val reps: Int? = null
)

@Entity(tableName = "lookup_options", indices = [Index(value = ["type", "name"], unique = true), Index("type"), Index("deleted")])
data class LookupOptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val name: String,
    val orderIndex: Int = 0,
    val deleted: Boolean = false
)

object LookupTypes {
    const val TRAINING_PART = "training_part"
    const val EQUIPMENT = "equipment"
    const val MEAL = "meal"
}

@Entity(tableName = "food_entries", indices = [Index("dateEpochDay"), Index("foodId")])
data class FoodEntryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val dateEpochDay: Long, val meal: String, val foodId: String?,
    val foodNameSnapshot: String, val stateSnapshot: String, val grams: Double, val unit: String = "g", val kcal100Snapshot: Double,
    val protein100Snapshot: Double, val carbs100Snapshot: Double, val fat100Snapshot: Double, val fiber100Snapshot: Double,
    val sodium100Snapshot: Double? = null, val actualKcal: Double, val actualProtein: Double, val actualCarbs: Double, val actualFat: Double,
    val actualFiber: Double, val actualSodium: Double? = null, val notes: String = "", val sortIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "body_records", indices = [Index(value = ["dateEpochDay"], unique = true)])
data class BodyRecordEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val dateEpochDay: Long, val weightKg: Double,
    val bodyFatPercent: Double? = null, val skeletalMuscleKg: Double? = null, val waistCm: Double? = null, val chestCm: Double? = null,
    val hipCm: Double? = null, val thighCm: Double? = null, val armCm: Double? = null, val notes: String = "", val photoPath: String? = null)

@Entity(tableName = "recovery_records", indices = [Index(value = ["dateEpochDay"], unique = true)])
data class RecoveryRecordEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val dateEpochDay: Long, val sleepHours: Double? = null,
    val sleepQuality: Int? = null, val fatigue: Int? = null, val soreness: Int? = null, val stress: Int? = null, val restingHeartRate: Int? = null, val notes: String = "")

@Entity(tableName = "training_templates")
data class TrainingTemplateEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val bodyParts: String, val payload: String, val notes: String = "", val builtIn: Boolean = false, val deleted: Boolean = false)

@Entity(tableName = "meal_templates")
data class MealTemplateEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val payload: String, val notes: String = "", val builtIn: Boolean = false, val deleted: Boolean = false)

@Entity(tableName = "training_template_exercises", foreignKeys = [ForeignKey(entity = TrainingTemplateEntity::class, parentColumns = ["id"], childColumns = ["templateId"], onDelete = ForeignKey.CASCADE)], indices = [Index("templateId"), Index("exerciseId")])
data class TrainingTemplateExerciseEntity(@PrimaryKey(autoGenerate = true) val id:Long=0,val templateId:Long,val exerciseId:String?,val orderIndex:Int,
    val exerciseNameSnapshot:String,val muscleSnapshot:String,val recordTypeSnapshot:String,val defaultSets:Int=3,val defaultWeightKg:Double?=null,val defaultReps:Int?=null,val defaultRir:Double?=2.0,val notes:String="",val supersetGroupId:String?=null)

@Entity(tableName = "seed_markers")
data class SeedMarkerEntity(@PrimaryKey val key:String,val initialized:Boolean=true)

@Entity(tableName = "meal_template_items", foreignKeys = [ForeignKey(entity = MealTemplateEntity::class, parentColumns = ["id"], childColumns = ["templateId"], onDelete = ForeignKey.CASCADE)], indices = [Index("templateId"), Index("foodId")])
data class MealTemplateItemEntity(@PrimaryKey(autoGenerate = true) val id:Long=0,val templateId:Long,val foodId:String?,val meal:String,val orderIndex:Int,
    val foodNameSnapshot:String,val stateSnapshot:String,val grams:Double,val kcal100Snapshot:Double,val protein100Snapshot:Double,val carbs100Snapshot:Double,val fat100Snapshot:Double,val fiber100Snapshot:Double,val sodium100Snapshot:Double?=null)

@Entity(tableName = "progress_photos", indices = [Index("dateEpochDay")])
data class ProgressPhotoEntity(@PrimaryKey(autoGenerate = true) val id:Long=0,val dateEpochDay:Long,val localPath:String,val caption:String="",val createdAt:Long=System.currentTimeMillis())

@Entity(tableName = "daily_training_summaries")
data class DailyTrainingSummaryEntity(@PrimaryKey val dateEpochDay:Long,val workoutCount:Int,val durationSeconds:Long,val workingSets:Int,val totalReps:Int,val totalVolumeKg:Double,val updatedAt:Long=System.currentTimeMillis())

@Entity(tableName = "daily_nutrition_summaries")
data class DailyNutritionSummaryEntity(@PrimaryKey val dateEpochDay:Long,val kcal:Double,val protein:Double,val carbs:Double,val fat:Double,val fiber:Double,val sodium:Double?,val updatedAt:Long=System.currentTimeMillis())

@Entity(tableName="workout_runtime_state", foreignKeys=[ForeignKey(entity=WorkoutEntity::class,parentColumns=["id"],childColumns=["workoutId"],onDelete=ForeignKey.CASCADE)])
data class WorkoutRuntimeEntity(
    @PrimaryKey val workoutId:Long,
    val selectedUnitKey:String?=null,
    val activeSetId:Long?=null,
    val anchorSetId:Long?=null,
    val anchorWallMillis:Long?=null,
    val anchorElapsedMillis:Long?=null,
    val anchorBootId:Long?=null
)
