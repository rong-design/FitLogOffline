# 训练·饮食

完全离线、无需账号的 Android 私人健身日志，最低支持 Android 8.0（API 26）。应用按 `fitlog_07-25.xlsx` 内置 30 个常用训练动作和 65 种食材，数据只保存在设备本地，Manifest 不声明 `INTERNET` 权限。

## 已实现功能

- 首页：今日训练、营养、身体状态、7 天变化；设置旁可复制今日摘要，包含训练总时长和正式组时长。默认摘要只含原始记录，可在设置中选择追加分析数据。
- 训练：按可配置训练部位筛选历史；记录支持点击查看、长按复制、左滑删除，左下角悬浮按钮新建；详情可保存为模板，点击“修改”后才进入编辑；动作卡可稳定折叠，展开后标题吸顶，不会在向下滚动组记录时被遮挡；可在已有动作或组前插入，删除动作及组均需确认，组删除可撤销；自重动作只记录次数，其他动作记录重量与次数。
- 饮食：可配置、可折叠餐次显示能量、碳水、蛋白和脂肪小计，展开后餐次标题吸顶；新增食材按包装填写能量 kJ/100g 和钠 mg/100g，应用自动换算并保存兼容历史的 kcal 快照；支持名称/别名/拼音搜索、连续添加、克数编辑、历史复制和饮食模板。
- 身体与恢复：体重、体脂、骨骼肌量、围度和备注；睡眠、静息心率、疲劳、酸痛、压力和备注；输入自动保存，再次进入显示空白草稿，历史仍保留；进度照片仅保存在本机私有目录。
- 分析：7/14/30/90 天训练量、有效组、多公式综合估算 1RM、体重和营养趋势；支持同部位最近 5/10/20/自定义次数对比，以及完全本地的规则提示。
- 数据：CSV（UTF-8 BOM）和 19 工作表 XLSX，覆盖全部 Room 业务表与字段；`.fitbackup` v2 无损备份逐文件、逐表、逐照片校验并支持恢复回滚；WorkManager 每日/每周本地自动备份与保留策略。
- 设置：默认男、1995-09、175 cm；单位、营养目标、训练默认值、深/浅/跟随系统主题及 Android 12+ 动态颜色。

## 架构

单 Activity + Jetpack Compose，单模块严格分包。Room 是业务数据的单一可信源；Repository 封装事务和快照规则；纯计算、备份、导出、设置分别位于 `domain`、`backup`、`export`、`settings`。数据库当前 schema 为 6，并保留 v1→v2→v3→v4→v5→v6 迁移及导出 schema。

## 构建与验证

需要 JDK 21、Android SDK/Build Tools 35。Windows 示例：

```powershell
$env:JAVA_HOME='D:\AndroidToolchain\fitlog\jdk'
$env:ANDROID_SDK_ROOT='D:\AndroidToolchain\fitlog\sdk'
$env:GRADLE_USER_HOME='D:\AndroidToolchain\gradle-cache'
./gradlew clean
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

数据和性能脚本：

```powershell
python scripts/validate_data.py
python scripts/generate_performance_data.py
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。

## 数据与限制

备份通过系统文件选择器保存，不依赖云盘 API；恢复前验证清单、SHA-256 和 SQLite 完整性，失败时自动回滚。内置营养值按每 100g 可食部整理，品牌补剂应优先以实际包装标签为准；数据适合个人记录估算，不应视为医疗建议。备份加密是可选项，本版本未启用；请自行妥善保管备份文件。
