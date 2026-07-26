# 训练·饮食

完全离线、无需账号的 Android 私人健身日志，最低支持 Android 8.0（API 26）。应用按 `fitlog_07-25.xlsx` 内置 30 个常用训练动作和 65 种食材，数据只保存在设备本地，Manifest 不声明 `INTERNET` 权限。

## 已实现功能

- 首页：今日训练、营养、身体状态、7 天变化；设置旁可复制分区排版的今日摘要，包含训练总时长和正式组时长，并可分别选择是否加入每组组时间和分析数据。
- 训练：按可配置训练部位筛选历史；训练编辑顶栏常驻撤销/反撤销、日期、部位和动作数；展开动作标题吸顶；超级组使用独立统一卡片，每轮包含全部动作并统一新增、删除、完成和记录一份组时间。普通动作与其他组类别维持原卡片。组时间在结束训练时冻结，之后修改不会重算；左滑删除必须超过屏幕宽度三分之二。
- 饮食：常驻顶栏保留撤销/反撤销和数据库操作；可配置、可折叠餐次显示能量与宏量营养小计，展开后餐次标题吸顶；左滑删除必须超过屏幕宽度三分之二；新增食材按包装填写能量 kJ/100g 和钠 mg/100g，应用自动换算并保存兼容历史的 kcal 快照。
- 身体与恢复：体重、体脂、骨骼肌量、围度和备注；睡眠、静息心率、疲劳、酸痛、压力和备注；输入自动保存，再次进入显示空白草稿，历史仍保留；进度照片仅保存在本机私有目录。
- 分析：7/14/30/90 天训练量、有效组、多公式综合估算 1RM、体重和营养趋势；支持同部位最近 5/10/20/自定义次数对比，以及完全本地的规则提示。
- 数据：CSV（UTF-8 BOM）和 19 工作表 XLSX，覆盖全部 Room 业务表与字段；`.fitbackup` v2 无损备份逐文件、逐表、逐照片校验并支持恢复回滚；WorkManager 每日/每周本地自动备份与保留策略。
- 设置：用户的有效操作或输入自动保存，不需要额外点击保存按钮。
- 设置：默认男、1995-09、175 cm；单位、营养目标、训练默认值、深/浅/跟随系统主题及 Android 12+ 动态颜色。

## 架构

单 Activity + Jetpack Compose，单模块严格分包。Room 是业务数据的单一可信源；Repository 封装事务和快照规则；纯计算、备份、导出、设置分别位于 `domain`、`backup`、`export`、`settings`。数据库当前 schema 为 7，并保留 v1→v2→v3→v4→v5→v6→v7 迁移及导出 schema。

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
