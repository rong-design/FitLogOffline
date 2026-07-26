# `.fitbackup` 格式

`.fitbackup` 是 ZIP 容器，当前格式版本为 2，数据库 schema 为 5：

```text
manifest.json
database/fitlog.db
preferences/settings.json
media/progress_photos/*
checksums.sha256
README.txt
```

清单包含格式版本、实际数据库版本、应用版本、创建时间、平台、文件数、是否含照片、摘要算法，以及全部 17 张 Room 业务表的记录数。`checksums.sha256` 覆盖数据库、设置和每张由数据库引用的照片。

创建前执行 WAL checkpoint。验证阶段防止 ZIP 路径穿越，检查必需文件、格式版本、数据库实际 `user_version`、每个 SHA-256、照片数量、逐表记录数，并对 SQLite 执行 `PRAGMA integrity_check`。恢复先检查剩余空间并保存当前数据库、设置和照片的临时回滚副本；替换数据库前清理 `-wal`、`-shm` 和 `-journal` 边文件，并把照片路径迁移到当前设备的应用私有目录。任何替换、路径迁移或设置恢复失败都会恢复原数据。恢复成功后应用重启，以安全地重新打开 Room。

验证器继续接受旧格式 v1 备份，并以备份数据库本身的实际 schema 为准；高于当前 schema 的备份会被拒绝，旧 schema 会由 Room 的非破坏迁移在重启时升级。

自动备份保存在应用私有 `files/backups`，可选每日或每周执行，要求存储空间非低位，并按 1–30 份保留策略清理旧文件。
