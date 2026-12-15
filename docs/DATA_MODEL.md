# 数据模型

当前使用 Room schema 9。下文列出核心关系。

- `workouts` → `workout_exercises` → `training_sets` → `training_set_rounds`，子表外键级联删除。
- `food_entries` 保存食材 ID（可空）、名称、生熟状态、每 100g 营养和实际营养快照。
- `body_records`、`recovery_records` 按本地 `epochDay` 唯一记录每日状态。
- `training_templates` → `training_template_exercises`；`meal_templates` → `meal_template_items`。
- `progress_photos` 只保存应用私有目录的本地路径。
- `daily_training_summaries`、`daily_nutrition_summaries` 是可重建派生数据。
- `lookup_options` 保存可由用户新增、改名和隐藏的训练部位、器械与餐次选项。

动作新增 `weightedExercise` 标记；负重动作的新训练组会把最近空腹体重保存到 `bodyweightSnapshotKg`。训练组的 `startedAt` 和 `completedAt` 保存实际训练时间，`groupTimeSeconds` 保存两组结束之间的可空历史快照；训练结束后这三个计时字段全部冻结，再次编辑重量、次数、完成状态、备注或顺序均不会写入或重算。`workout_exercises.supersetGroupId` 保存可空超级组关系；相邻同标识动作在界面合并展示，但组记录仍分别关联原训练动作，模板动作携带同一快照。训练与饮食模板使用 `deleted` 墓碑，`seed_markers` 区分首次播种与用户主动删除。动作和食材主表包含 `builtIn`、`userCreated`、`favorite`、`deleted`、使用次数和最近使用时间。日期存本地 epoch day，内部标准单位为 kg、g、cm、kcal；食材录入和导出使用 kJ，通过纯函数双向换算。钠统一为 mg/100g，可空。

`MIGRATION_1_2` 新增模板明细、进度照片和每日汇总表；`MIGRATION_2_3` 新增可配置选项、负重动作标记和组完成时间；`MIGRATION_3_4` 新增训练编辑状态、动作每侧属性和多轮组子表；`MIGRATION_4_5` 新增组开始时间。`MIGRATION_5_6` 替换动作/食材主数据并保留历史快照。`MIGRATION_6_7` 仅追加可空组时间、超级组、模板删除标记和播种标记；旧训练、模板与设置不被覆盖，旧记录组时间保持为空。`app/schemas/` 保存 v1–v8 Room schema。

## v8 增量

workout_exercises 追加可空 bodyweightSnapshot、weightedSnapshot、perSideSnapshot，后续主数据修改不改变已有训练语义。旧记录仅在历史类型/组快照能证明时补值，不把未知值假定为当前主数据。

training_sets 追加 completionElapsedMillis、completionBootId、completionSequence；workout_runtime_state 保存已选动作、当前组和计时锚点，外键关联 workouts 并级联删除。进程重建通过 Room 恢复；同次设备启动优先使用单调时钟，重启后回退墙上时间并处理负间隔异常。首次完成不伪造上一次间歇。

身体/恢复补丁以字段存在与否区分保留、替换和显式清空；同日记录保持主键及其他快照。会话撤销以 before/after 快照恢复，并在当前数据已独立变化时拒绝覆盖。历史正式组数与有效组数分开：正式组数是完成的非热身组，有效组还要求 RIR 为空或不大于 3。

设备启动标识在本机保存随机令牌，不随可迁移备份导出；不同设备即使 BOOT_COUNT 相同也使用不同锚点身份。无法确认启动标识时优先回退墙上时间。

## 2.1.0

Room 8 → 9 增加 sheets_link、sheets_versions 和 edit_baselines。原有业务表不变，升级后重建统计。
