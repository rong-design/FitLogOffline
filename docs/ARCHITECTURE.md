# 架构

应用采用单 Activity、Jetpack Compose 和单模块严格分包，避免离线个人应用因多模块增加构建与迁移成本。

- `feature/`：首页、训练、饮食、身体、分析和设置界面。
- `data/`：Room 实体、DAO、数据库、迁移和 Repository。Room 是业务数据的单一可信源。
- `domain/`：训练量、有效负荷、Epley + Brzycki 综合 1RM、今日摘要、有效组、营养缩放和体重趋势等纯函数。
- `backup/`：完整备份、验证、恢复回滚、WorkManager 自动备份。
- `export/`：CSV 与轻量 OOXML XLSX 写入器。
- `settings/`：DataStore 用户配置及 JSON 快照。

UI 通过 Flow 观察 Room，文件和数据库操作在协程 IO 调度器执行，界面状态只在主线程更新。历史训练动作、训练组、饮食条目保存不可变快照，主数据后续编辑或软删除不会改写历史。日报汇总按受影响日期增量重算，也可在设置中全量重建。

## 2.0 状态与持久化

TrainingWorkbenchViewModel、NutritionWorkbenchViewModel、BodyRecordViewModel 管理高频编辑状态与命令。SessionWriteStore 持有应用会话串行写入队列，错误保留并提供重试与 flush；存储失败维持写入顺序，输入校验错误允许补填后重试。SessionUndoStore 持有跨页面撤销栈，失败撤销不丢失条目。

DatabaseSnapshots 在 Room 事务内逐表复制，供流式备份和导出使用。RestoreJournal 的持久化 pending 标记保障进程中断后的回滚。ui/AppTheme 统一三套主题与布局尺度，PhotoThumbnails 在 IO 线程进行有界解码及 EXIF 变换。

## 2.0.6 锁屏训练通知

TrainingSessionCommands 在 Room 事务内复用训练完成校验、复杂组处理、计时和下一项选择；训练页与通知接入同一个 SessionWriteQueue。TrainingNotifications 观察训练相关表失效事件，读取一致性快照后更新固定 ID 的静默通知。收起、展开共用信息区及一次计算的 Chronometer 锚点；展开仅追加数值调整和成员/轮次导航，不运行每秒刷新任务或常驻前台服务。

非导出的 TrainingNotificationReceiver 仅接受显式、不可变 PendingIntent，使用 goAsync 在后台等待初始化并执行短操作。操作绑定设备会话令牌、训练、当前组和成员/轮次标识；每次写入前重新验证授权、训练状态与目标，防止旧按钮误改新组。完成与当前组推进在同一事务提交，存储失败留在原组并支持通知内重试。

用户开关保存在 DataStore 并纳入备份，默认关闭。设备会话、显示焦点、暂停标记及重试目标属于设备本地交互状态，保存在私有 SharedPreferences，不进入备份；IO 线程同步提交会话后才发布按钮。恢复前使会话失效并移除观察者，避免恢复后继续使用旧按钮。Room schema 8、备份格式 3 不变。

## 2.1.0

Room 9 是业务数据来源。唯一联网例外是主动开启的 Google Sheets 同步，详见 [同步设计](SHEETS_2_1_2.md)。录入不依赖网络。
