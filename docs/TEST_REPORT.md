# 训练·饮食 2.0 验证报告

验证时间：2026-10-29T14:40:12+08:00。最终构建会话 96687 退出码 0，`BUILD SUCCESSFUL in 5m 21s`。

## 结果

- 数据验证：30 个动作、65 种食材，能量 kJ、宏量营养一致性通过；62/65 有钠数据。
- JVM/Robolectric：105 项，失败 0、错误 0、跳过 0。
- Lint：No issues found（0 错误、0 警告）。
- Debug APK 组装成功；包名 com.fitlog.offline，版本 2.0（8），最低 API 26，目标 API 35。
- APK v2 签名验证通过。签名证书摘要与本次改造中前一阶段构建一致，未更换密钥。
- 成品 APK 没有 INTERNET / ACCESS_NETWORK_STATE；系统自动备份关闭。
- 原始 APK 和交付副本的 SHA-256 一致，成品修改时间晚于受检源码。

## 验证命令

```powershell
python scripts/validate_data.py
gradle.bat testDebugUnitTest lintDebug assembleDebug --offline --no-daemon --max-workers=2 '-Pkotlin.compiler.execution.strategy=in-process'
apksigner.bat verify --verbose --print-certs app-debug.apk
aapt.exe dump badging app-debug.apk
aapt.exe dump permissions app-debug.apk
```

使用已有本机 JDK 21、SDK/Build Tools 35、Gradle 8.9 与离线依赖缓存。最后一轮使用进程内 Kotlin 编译，避免编译守护进程连接问题。SDK XML v4/v3 的工具提示没有导致任务失败。

## 场景与证据

训练覆盖快速字段修改、并发加减、长按与松手、大字体/小宽度直接输入、缺少输入补填重试、跨动作间歇、取消完成、重建恢复、整轮超级组与历史时间冻结。记录覆盖部分字段更新、显式清空、非法值保护、快照撤销和新的独立修改保护。数据覆盖 v1→v8 迁移、v7 历史快照、v1/v2/schema7 备份恢复、v3 数据/设置/照片往返、损坏拒绝、中断标记回滚及自增 ID 保留。统计覆盖未结束训练/未完成组/热身排除、多轮、左右次数、正式组与有效组、SQL 先筛选后取最近 N 次；导出覆盖 21 表、数值类型与新计时字段。照片测试验证有界采样与 EXIF 旋转。

| 测试类 | 项数 |
|---|---:|
| BackupRoundTripTest | 2 |
| CoreLogicTest | 21 |
| CoreUiFlowTest | 3 |
| DatabaseRepositoryTest | 37 |
| DeviceClockTest | 1 |
| IntervalClockTest | 6 |
| LegacyBackupTest | 1 |
| MigrationTest | 1 |
| PhotoThumbnailTest | 1 |
| QuickAdjustUiTest | 3 |
| RecordPatchesTest | 3 |
| RestoreJournalTest | 2 |
| Schema8MigrationTest | 1 |
| SessionStateTest | 4 |
| TodaySummaryBuilderTest | 4 |
| TrainingSessionTest | 5 |
| WorkbenchRecordsTest | 2 |
| WriteAndSummaryTest | 8 |

## 成品标识

APK SHA-256：`8E8C6BADAF153D878151168638A34D5907E5AE3176C26D3C038E7B417939174F`

证书 SHA-256：`e3d0ea03d8122b987e7c014497a8a373049a020a59de7e5255af6f070b53b8dc`

源码摘要清单：artifacts/2.0/source-manifest.sha256。完整测试、构建、数据校验和 APK 检查结果与安装包一起保留在 artifacts/2.0。

## 验证边界

按用户要求未运行模拟器、真机和设备端测试。Robolectric/Compose 检查在宿主机执行，不代表真实设备的像素显示、触摸体验、帧率、后台行为、系统文件选择器或覆盖安装已通过验收。

这是沿用现有 Debug 签名的本地候选包；更早安装包已不在构建目录，未与该安装包做证书比对，也没有进行在机安装升级。Room 非破坏迁移与历史保留由宿主机迁移测试证明。

本次实际模型为 GPT-6.1 Sol，推理强度 High；依据本地会话 turn_context 核对，不是把方案建议当作实际设置。
