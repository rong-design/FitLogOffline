package com.fitlog.offline.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {
    val MIGRATION_1_2=object:Migration(1,2){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS `training_template_exercises` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `templateId` INTEGER NOT NULL, `exerciseId` TEXT, `orderIndex` INTEGER NOT NULL, `exerciseNameSnapshot` TEXT NOT NULL, `muscleSnapshot` TEXT NOT NULL, `recordTypeSnapshot` TEXT NOT NULL, `defaultSets` INTEGER NOT NULL, `defaultWeightKg` REAL, `defaultReps` INTEGER, `defaultRir` REAL, `notes` TEXT NOT NULL, FOREIGN KEY(`templateId`) REFERENCES `training_templates`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_training_template_exercises_templateId` ON `training_template_exercises` (`templateId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_training_template_exercises_exerciseId` ON `training_template_exercises` (`exerciseId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `meal_template_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `templateId` INTEGER NOT NULL, `foodId` TEXT, `meal` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `foodNameSnapshot` TEXT NOT NULL, `stateSnapshot` TEXT NOT NULL, `grams` REAL NOT NULL, `kcal100Snapshot` REAL NOT NULL, `protein100Snapshot` REAL NOT NULL, `carbs100Snapshot` REAL NOT NULL, `fat100Snapshot` REAL NOT NULL, `fiber100Snapshot` REAL NOT NULL, `sodium100Snapshot` REAL, FOREIGN KEY(`templateId`) REFERENCES `meal_templates`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_template_items_templateId` ON `meal_template_items` (`templateId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_template_items_foodId` ON `meal_template_items` (`foodId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `progress_photos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateEpochDay` INTEGER NOT NULL, `localPath` TEXT NOT NULL, `caption` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_progress_photos_dateEpochDay` ON `progress_photos` (`dateEpochDay`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `daily_training_summaries` (`dateEpochDay` INTEGER NOT NULL, `workoutCount` INTEGER NOT NULL, `durationSeconds` INTEGER NOT NULL, `workingSets` INTEGER NOT NULL, `totalReps` INTEGER NOT NULL, `totalVolumeKg` REAL NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`dateEpochDay`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `daily_nutrition_summaries` (`dateEpochDay` INTEGER NOT NULL, `kcal` REAL NOT NULL, `protein` REAL NOT NULL, `carbs` REAL NOT NULL, `fat` REAL NOT NULL, `fiber` REAL NOT NULL, `sodium` REAL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`dateEpochDay`))")
    }}
    val MIGRATION_2_3=object:Migration(2,3){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE `exercises` ADD COLUMN `weightedExercise` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `exercises` SET `weightedExercise`=1 WHERE `recordType`='自重加负重×次数'")
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `completedAt` INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS `lookup_options` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `name` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `deleted` INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_lookup_options_type_name` ON `lookup_options` (`type`, `name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_lookup_options_type` ON `lookup_options` (`type`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_lookup_options_deleted` ON `lookup_options` (`deleted`)")
    }}
    val MIGRATION_3_4=object:Migration(3,4){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE `workouts` ADD COLUMN `editing` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `exercises` ADD COLUMN `perSideWeight` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `exercises` SET `perSideWeight`=1 WHERE `unilateral`=1 OR `recordType`='单边重量×次数'")
        db.execSQL("CREATE TABLE IF NOT EXISTS `training_set_rounds` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trainingSetId` INTEGER NOT NULL, `roundIndex` INTEGER NOT NULL, `weightKg` REAL, `reps` INTEGER, FOREIGN KEY(`trainingSetId`) REFERENCES `training_sets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_training_set_rounds_trainingSetId` ON `training_set_rounds` (`trainingSetId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_training_set_rounds_trainingSetId_roundIndex` ON `training_set_rounds` (`trainingSetId`, `roundIndex`)")
    }}
    val MIGRATION_4_5=object:Migration(4,5){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `startedAt` INTEGER")
    }}
    val MIGRATION_5_6=object:Migration(5,6){override fun migrate(db:SupportSQLiteDatabase){
        // 历史训练和饮食使用不可变快照；替换主数据不会改写历史记录。
        db.execSQL("DELETE FROM `exercises`")
        db.execSQL("DELETE FROM `foods`")
        db.execSQL("DELETE FROM `training_templates` WHERE `builtIn`=1")
        db.execSQL("DELETE FROM `meal_templates` WHERE `builtIn`=1")
    }}
    val MIGRATION_6_7=object:Migration(6,7){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE `workout_exercises` ADD COLUMN `supersetGroupId` TEXT")
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `groupTimeSeconds` INTEGER")
        db.execSQL("ALTER TABLE `training_templates` ADD COLUMN `deleted` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `meal_templates` ADD COLUMN `deleted` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `training_template_exercises` ADD COLUMN `supersetGroupId` TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS `seed_markers` (`key` TEXT NOT NULL, `initialized` INTEGER NOT NULL, PRIMARY KEY(`key`))")
        // 已有安装视为完成过首次播种，升级后不会把用户删掉的默认模板重新补回。
        db.execSQL("INSERT OR REPLACE INTO `seed_markers` (`key`,`initialized`) VALUES ('training_templates',1),('meal_templates',1)")
    }}
    val MIGRATION_7_8=object:Migration(7,8){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE `workout_exercises` ADD COLUMN `bodyweightSnapshot` INTEGER")
        db.execSQL("ALTER TABLE `workout_exercises` ADD COLUMN `weightedSnapshot` INTEGER")
        db.execSQL("ALTER TABLE `workout_exercises` ADD COLUMN `perSideSnapshot` INTEGER")
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `completionElapsedMillis` INTEGER")
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `completionBootId` INTEGER")
        db.execSQL("ALTER TABLE `training_sets` ADD COLUMN `completionSequence` INTEGER")
        // Only derive semantics that the historical record itself proves.
        db.execSQL("UPDATE workout_exercises SET bodyweightSnapshot=CASE WHEN recordTypeSnapshot='自重×次数' THEN 1 WHEN recordTypeSnapshot IN ('重量×次数','单边重量×次数','自重加负重×次数') THEN 0 ELSE NULL END")
        db.execSQL("UPDATE workout_exercises SET weightedSnapshot=1 WHERE recordTypeSnapshot='自重加负重×次数' OR EXISTS(SELECT 1 FROM training_sets s WHERE s.workoutExerciseId=workout_exercises.id AND (s.bodyweightSnapshotKg IS NOT NULL OR s.extraLoadKg IS NOT NULL))")
        db.execSQL("UPDATE workout_exercises SET perSideSnapshot=(SELECT MIN(s.perSideWeight) FROM training_sets s WHERE s.workoutExerciseId=workout_exercises.id GROUP BY s.workoutExerciseId HAVING MIN(s.perSideWeight)=MAX(s.perSideWeight))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `workout_runtime_state` (`workoutId` INTEGER NOT NULL, `selectedUnitKey` TEXT, `activeSetId` INTEGER, `anchorSetId` INTEGER, `anchorWallMillis` INTEGER, `anchorElapsedMillis` INTEGER, `anchorBootId` INTEGER, PRIMARY KEY(`workoutId`), FOREIGN KEY(`workoutId`) REFERENCES `workouts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
    }}

    val MIGRATION_8_9=object:Migration(8,9){override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS sheets_link (id INTEGER NOT NULL PRIMARY KEY, target TEXT NOT NULL, epoch TEXT NOT NULL, enabled INTEGER NOT NULL, problem TEXT NOT NULL, lastSuccess INTEGER, pausedForAuth INTEGER NOT NULL, height REAL NOT NULL, weightUnit TEXT NOT NULL, foodUnit TEXT NOT NULL, lengthUnit TEXT NOT NULL, energyUnit TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS sheets_versions (sequence INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, version TEXT NOT NULL, day INTEGER NOT NULL, event TEXT NOT NULL, created INTEGER NOT NULL, due INTEGER NOT NULL, mergeKey TEXT NOT NULL, digest TEXT NOT NULL, payload TEXT NOT NULL, sent INTEGER, started INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS edit_baselines (workoutId INTEGER NOT NULL PRIMARY KEY, day INTEGER NOT NULL, snapshot TEXT NOT NULL)")
        db.execSQL("INSERT OR REPLACE INTO seed_markers VALUES ('summary_v9',0)")
    }}
}
