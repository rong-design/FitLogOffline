# 训练·饮食 2.1.2

**versionCode 17** · Android 8.0 起 · Room 9 · 备份格式 3

记录、统计、摘要、通知、导出和备份均可离线使用，无需登录。唯一的联网功能是默认关闭的 Google Sheets 同步，仅在主动授权后向指定的「健身饮食」表发送记录。应用声明网络权限，禁用明文传输。内置 30 个训练动作和 65 种食材。

- [服务账号 JSON 导入和首次连接说明](docs/USER_GUIDE_2_1_2.md)
- [本版验证结果](docs/TEST_REPORT_2_1_2.md)
- [训练、饮食和身体记录操作说明](docs/USER_GUIDE_2_1_0.md)
- [同步数据、重试和恢复设计](docs/SHEETS_2_1_2.md)

## 从源码构建

默认构建不含个人表格 ID。需要同步时，在未纳入 Git 的本机 local.properties 中设置 `fitlog.sheetsId`，重新构建后在手机端导入服务账号 JSON。不要将私钥写入代码、Gradle 属性或安装包。详见 [构建与发布](docs/BUILD_AND_RELEASE.md) 和 [隐私说明](docs/PRIVACY.md)。

## 常用操作

- 训练工作台：横向切换动作，已完成组收成紧凑行，当前组展开。重量与次数各有 48dp 加减触区，支持长按连调和点击数字直接输入；重量步长按动作保存。
- 每组行末对勾是唯一完成入口；超级组勾选会完成同一轮全部动作。组间歇直接显示在当前组原位置，无第二计时卡或重复的“完成本组”按钮。相邻完成之间的间隔包含下一组执行时间，训练结束后冻结。
- 饮食工作台：横向餐次、当餐小计、连续搜索添加、行内重量加减与直接输入。复制前预览来源条目和目标数量，追加、覆盖均支持会话内撤销。
- 身体与恢复：独立字段更新、可选值显式清空、历史编辑和删除撤销；空白快捷输入不会覆盖已有数据。照片网格支持大图查看，在后台有界解码和 EXIF 方向校正，原图保存在本机。
- 今天与分析：训练、饮食同等入口；7 日均值按自然日窗口计算，趋势横轴使用真实日期，缺记录日期留空并可展开精确逐日数值；同部位比较在 SQL 筛选后才取最近 N 次。
- 三套共用布局的主题：克制专业、运动仪表盘、轻盈生活记录；均可配合深色、浅色或跟随系统，新安装默认浅色蓝灰。设置按六个分组组织，有效输入自动保存。
- 数据：Room v9 非破坏迁移；跨页面会话撤销；可等待、可重试的串行写入队列；已结束训练的完成正式组参与历史训练量统计，热身组不计入。
- 备份：v3 一致性事务快照、逐文件流式打包和 SHA-256 校验，本地临时文件验证后转正；兼容 v1/v2，恢复覆盖前建立持久化回滚标记。
- 导出：21 工作表 XLSX / CSV，后台从一致性快照逐行写入，含完整组字段、语义/计时快照和会话状态。

详细操作见 [2.0 使用说明](docs/USER_GUIDE_2_0.md)，验证边界见 [测试报告](docs/TEST_REPORT.md)。按用户要求不运行模拟器、真机及设备端测试。

## 架构

单 Activity + Jetpack Compose。Room 是业务数据的可信源，Repository 负责事务和历史快照；训练、饮食及身体使用 ViewModel，应用会话持有写入队列与撤销栈。纯计算、备份、导出、设置分别位于 `domain`、`backup`、`export`、`settings`。当前数据库 schema 为 9，保留 v1→v9 迁移与 schema。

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
