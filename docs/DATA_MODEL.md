# 数据模型

当前 Room schema 版本为 6，核心关系如下：

- `workouts` → `workout_exercises` → `training_sets` → `training_set_rounds`，子表外键级联删除。
- `food_entries` 保存食材 ID（可空）、名称、生熟状态、每 100g 营养和实际营养快照。
- `body_records`、`recovery_records` 按本地 `epochDay` 唯一记录每日状态。
- `training_templates` → `training_template_exercises`；`meal_templates` → `meal_template_items`。
- `progress_photos` 只保存应用私有目录的本地路径。
- `daily_training_summaries`、`daily_nutrition_summaries` 是可重建派生数据。
- `lookup_options` 保存可由用户新增、改名和隐藏的训练部位、器械与餐次选项。

动作新增 `weightedExercise` 标记；负重动作的新训练组会把最近空腹体重保存到 `bodyweightSnapshotKg`。训练组的 `startedAt` 在首次录入重量、次数或完成时自动记录，`completedAt` 保存勾选完成时间；两者只用于正式组时长与相邻组休息计算，不在训练记录中展示。动作和食材主表包含 `builtIn`、`userCreated`、`favorite`、`deleted`、使用次数和最近使用时间。日期存本地 epoch day，内部标准单位为 kg、g、cm、kcal；食材录入和导出使用 kJ，通过纯函数双向换算。钠统一为 mg/100g，可空。

`MIGRATION_1_2` 新增模板明细、进度照片和每日汇总表；`MIGRATION_2_3` 新增可配置选项、负重动作标记和组完成时间；`MIGRATION_3_4` 新增训练编辑状态、动作每侧属性和多轮组子表；`MIGRATION_4_5` 新增组开始时间。`MIGRATION_5_6` 按产品要求清空动作/食材主表和内置模板，启动后从新版 TSV 重建；`workout_exercises`、`food_entries` 和模板明细中的不可变快照不被改写，因此历史记录仍可读。`app/schemas/` 保存 v1–v6 Room schema。
