# 数据模型

当前 Room schema 版本为 7，核心关系如下：

- `workouts` → `workout_exercises` → `training_sets` → `training_set_rounds`，子表外键级联删除。
- `food_entries` 保存食材 ID（可空）、名称、生熟状态、每 100g 营养和实际营养快照。
- `body_records`、`recovery_records` 按本地 `epochDay` 唯一记录每日状态。
- `training_templates` → `training_template_exercises`；`meal_templates` → `meal_template_items`。
- `progress_photos` 只保存应用私有目录的本地路径。
- `daily_training_summaries`、`daily_nutrition_summaries` 是可重建派生数据。
- `lookup_options` 保存可由用户新增、改名和隐藏的训练部位、器械与餐次选项。

动作新增 `weightedExercise` 标记；负重动作的新训练组会把最近空腹体重保存到 `bodyweightSnapshotKg`。训练组的 `startedAt` 和 `completedAt` 保存实际训练时间，`groupTimeSeconds` 保存两组结束之间的可空历史快照；训练结束后这三个计时字段全部冻结，再次编辑重量、次数、完成状态、备注或顺序均不会写入或重算。`workout_exercises.supersetGroupId` 保存可空超级组关系；相邻同标识动作在界面合并展示，但组记录仍分别关联原训练动作，模板动作携带同一快照。训练与饮食模板使用 `deleted` 墓碑，`seed_markers` 区分首次播种与用户主动删除。动作和食材主表包含 `builtIn`、`userCreated`、`favorite`、`deleted`、使用次数和最近使用时间。日期存本地 epoch day，内部标准单位为 kg、g、cm、kcal；食材录入和导出使用 kJ，通过纯函数双向换算。钠统一为 mg/100g，可空。

`MIGRATION_1_2` 新增模板明细、进度照片和每日汇总表；`MIGRATION_2_3` 新增可配置选项、负重动作标记和组完成时间；`MIGRATION_3_4` 新增训练编辑状态、动作每侧属性和多轮组子表；`MIGRATION_4_5` 新增组开始时间。`MIGRATION_5_6` 替换动作/食材主数据并保留历史快照。`MIGRATION_6_7` 仅追加可空组时间、超级组、模板删除标记和播种标记；旧训练、模板与设置不被覆盖，旧记录组时间保持为空。`app/schemas/` 保存 v1–v7 Room schema。
