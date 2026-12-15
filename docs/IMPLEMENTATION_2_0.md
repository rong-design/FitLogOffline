# 2.0 实施与验收清单

范围以 APPROVED_PLAN_2_0.md 中用户批准的完整方案为准。实现与宿主机验证分别记录；模拟器、真机和设备端测试按用户要求不执行。

## 已实现的数据与状态基础

- [x] Room v8 非破坏迁移、动作语义快照、未知值保留、原历史时间快照保留。证据：Entities、Migrations、Schema8MigrationTest、MigrationTest。
- [x] 训练/饮食/身体 ViewModel，SavedStateHandle/保存状态、字段校验、应用会话串行写入、可等待 flush 与失败重试。证据：三个 Workbench/Body ViewModel、SessionWriteQueue、SessionStateTest、TrainingSessionTest、WorkbenchRecordsTest。
- [x] 跨页面撤销/重做，失败不丢条目，恢复数据库后清空旧栈；身体与饮食恢复以当前快照校验防止覆盖新修改。证据：SessionUndoHistory、Repository.restore*、相关会话/记录测试。
- [x] 重量/次数字段级更新及跨 Repository 的并发保护，保留完成、计时、RIR/RPE 等其他字段。证据：WriteAndSummaryTest。
- [x] 历史训练量只包括已结束训练的完成非热身组，多轮逐轮累计；左右次数训练量一致，正式组与有效组分别定义。证据：DAO 聚合、Repository 汇总、Dashboard、WriteAndSummaryTest。
- [x] 自然日七日均值、真实日期横轴、缺失日留空、精确逐日值；同部位比较在 SQL 筛选后 LIMIT。证据：BodyTrends、AnalyticsScreen、IntervalClockTest、comparisonFiltersBeforeTakingRecentRecords。
- [x] 身体/恢复部分补丁与显式清空、历史编辑及删除撤销。证据：RecordPatches、BodyRecordViewModel、RecordPatchesTest、WorkbenchRecordsTest。
- [x] 可注入时钟、单调时间、重启/未知启动标识的墙上时间回退、跨设备本地启动令牌、负时间异常。证据：IntervalClock、DeviceWorkoutClock、IntervalClockTest、DeviceClockTest、TrainingSessionTest。

## 已实现的界面

- [x] 当前动作工作台：动作横切、紧凑历史含组类型、当前组展开、临时历史编辑不改变计时目标、全动作完成提示。
- [x] 重量/次数独立 48dp 快捷加减、400ms 长按连调、直接输入、动作步长与完成前提交；小宽度/大字体改为纵向控件。
- [x] 行末对勾为唯一组完成入口；行内自动间歇、取消完成回退、超级组整轮完成及一份计时、结束后冻结。
- [x] 饮食单餐工作台、常用/收藏/搜索、连续添加保留位置、行内重量调节、记住餐次、复制范围预览与追加/覆盖撤销。
- [x] 今天页面训练/饮食同级入口、身体/恢复主次字段、照片后台缩略图网格与大图、真实日期趋势、六组设置。
- [x] 统一形状/字号/触区、展开动效、三套共用布局的主题；新安装默认浅色蓝灰，已有深浅偏好保留。
- [x] 后台导出任务不随切页取消，展示进度/结果与重试；本地备份列表显示时间、体积与保留策略。

界面宿主机证据：CoreUiFlowTest、QuickAdjustUiTest、PhotoThumbnailTest；没有设备像素级或真实触摸验收证据。

## 已实现的备份与导出

- [x] 在同一静止窗口协调设置写入及 Room 事务，流式复制一致性数据库、settings 与引用照片，保留 sqlite_sequence。
- [x] 流式 ZIP/SHA-256 与 21 表 CSV/XLSX Cursor 导出，后台处理、无全库/全图驻留内存。
- [x] 本地 .partial 验证后转正，成功备份后按正式文件执行保留策略；文档 URI 写完后回读验证。
- [x] v3 全状态备份，兼容 v1/v2；完整校验后先迁移候选库，再在持久化回滚保护下替换。
- [x] 跨进程 pending 标记，启动先恢复回滚副本，再打开业务数据库；失败时保留回滚材料并报告错误。

证据：DatabaseSnapshots、BackupManager、RestoreJournal、StreamingExport；BackupRoundTripTest、LegacyBackupTest、RestoreJournalTest、SessionStateTest。

## 最终交付门禁

- [x] 最终源码的数据验证、全部 JVM/Robolectric、Lint、Debug 组装成功。
- [x] APK 版本/包名、合并 Manifest、签名校验及摘要核对。
- [x] 2.0 APK、使用说明、迁移与备份说明、更新日志、验证报告与交付索引。

最终结果以 TEST_REPORT.md 与 artifacts/2.0/verification.json 为准，不把中间版本通过记录当作最终构建证据。

最终验收：105 项测试全部通过，Lint 无问题，Debug 组装与 APK 核查通过。详见 TEST_REPORT.md 和 artifacts/2.0/verification.json。
