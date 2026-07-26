# 架构

应用采用单 Activity、Jetpack Compose 和单模块严格分包，避免离线个人应用因多模块增加构建与迁移成本。

- `feature/`：首页、训练、饮食、身体、分析和设置界面。
- `data/`：Room 实体、DAO、数据库、迁移和 Repository。Room 是业务数据的单一可信源。
- `domain/`：训练量、有效负荷、Epley + Brzycki 综合 1RM、今日摘要、有效组、营养缩放和体重趋势等纯函数。
- `backup/`：完整备份、验证、恢复回滚、WorkManager 自动备份。
- `export/`：CSV 与轻量 OOXML XLSX 写入器。
- `settings/`：DataStore 用户配置及 JSON 快照。

UI 通过 Flow 观察 Room，文件和数据库操作在协程 IO 调度器执行，界面状态只在主线程更新。历史训练动作、训练组、饮食条目保存不可变快照，主数据后续编辑或软删除不会改写历史。日报汇总按受影响日期增量重算，也可在设置中全量重建。
