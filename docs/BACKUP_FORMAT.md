# .fitbackup v3

ZIP 容器包括 manifest.json、database/fitlog.db、preferences/settings.json、media/progress_photos/*、checksums.sha256 与 README.txt。当前格式 3，数据库 schema 9，共 22 张 Room 表。清单仍计数原有 19 张业务及状态表，另含历史编辑基线。连接与待发版本只保留空表结构。

创建时在一个 Room 事务内逐表复制数据库，连同 room_master_table、索引与 sqlite_sequence；不直接复制正在写入的 WAL 主文件，也不依赖低版本 SQLite 缺少的 VACUUM INTO。随后从快照读取照片引用，逐文件复制、计算 SHA-256、流式打包，内存不容纳整库或整批照片。捕获期间以共享锁暂停设置写入，并在同一 Room 事务内捕获数据库、设置与引用照片，形成一个静止窗口；设置由 DataStore 单次快照读取，底层存储引擎仍相互独立。

本地文件先写 .partial，验证 SQLite integrity_check、foreign_key_check、逐表数量和逐文件摘要，fsync 后改为正式文件名。系统文档 URI 先在本机生成并验证，再复制到所选位置并回读验证；系统提供者不保证原子重命名，失败文件可能需用户在文件管理器中处理。

恢复先完整解包和验证，拒绝路径越界与重复路径。先在临时候选数据库完成 Room 迁移和关联验证，再在 files/restore-journals/数据库名 下准备数据库、设置、照片回滚副本，全部写完后同步发布 pending 标记，再关闭旧 Room、替换数据与照片、重定位路径，使用已通过真实 Room 迁移链验证的候选数据库。全部成功后删除 pending 标记并重新打开应用页面。失败时回滚；进程在 pending 期间退出，下次启动在业务数据库打开前执行回滚。回滚本身失败会保留标记和副本并显示初始化错误，不会宣称已成功恢复。

读取格式 v1/v2，按数据库实际 user_version 校验；v2 不要求后来新增的 seed_markers/workout_runtime_state 清单项。旧数据库在持久化回滚保护内通过 Room v1→v8 迁移，不重写历史训练/营养快照。高于当前格式或 schema 的备份被拒绝。

自动备份使用 WorkManager，每日/每周、存储空间约束，保留 1–30 份；只有成功验证后的正式 fitlog_auto_*.fitbackup 参与清理，.partial 不计入。备份未加密，不上传、不联网。

2.0.6 设置 JSON 新增可选布尔字段 trainingLockScreenEnabled，缺失时默认 false；trainingKeepScreenOn 缺失时仍默认 true。此项不改变 v3 容器或 Room v8 schema。通知设备会话、按钮令牌、显示焦点和待重试操作不导出；应用恢复入口先使旧会话失效，进入进行中的训练页后才按恢复的用户开关重新发布通知。

## 2.1.0

备份格式 3，数据库 schema 9。设备连接和待发版本不随备份迁移，恢复后重新连接。编辑基线用于未提交历史记录的版本隔离。
