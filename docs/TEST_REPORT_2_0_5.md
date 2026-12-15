# FitLog 2.0.5 验证报告

2026-11-01；versionName 2.0.5 / versionCode 13；Room schema 8，备份格式 3。

## 最终结果

- 共 123 项主机侧 JVM/Robolectric/Compose 测试：122 通过，0 失败，0 错误，1 跳过。
- 跳过项：UserLegacyBackupTest 的原私人附件不在 本机测试附件目录。本轮未重新验证该附件；合成旧版备份兼容及完整备份恢复测试通过。
- 数据校验：OK exercises=30 foods=65 energy=kJ sodium=62/65 macro-check=passed。
- Lint：No issues found.；testDebugUnitTest lintDebug assembleDebug 完整执行成功（5m 22s）。
- APK v2 签名验证通过，与 2.0.4 证书一致，权限列表完全一致。没有 INTERNET、ACCESS_NETWORK_STATE 权限；既有 WorkManager 传递声明的 WAKE_LOCK 并非本功能新增权限，常亮功能仅使用窗口标志。
- 按要求未运行模拟器、真机或设备端测试。主机布局验证不等于设备视觉验收。

## 需求覆盖与证据

1. TrainingNumberUiTest 使用原生字体渲染验证 320、360、411 dp × 1.0、1.3、1.8 倍字体 × 22.5、99.5、999、100.5、4409.25，检查文本完整、重量与次数同排、六个操作入口均至少 48 dp。字形尺寸允许不足 1 px 的取整差异。生产代码的普通组、超级组和递增/递减轮次共用横向 QuickInputRow；数字采用受控字号，不新增输入长度上限。
2. QuickAdjustUiTest 验证直接输入 100.5、单次加减只执行一次、长按连续调整并在松手后停止。数值仍按原有规则验证和保存。
3. CoreUiFlowTest 用原生字体渲染检查短名称超级组成员明细为 28 dp，长名称完整显示、各成员独占一行；点击名称和成绩区均展开且不改写完成数据。普通短记录布局为 8 dp 外边距 + 48 dp 头部 + 28 dp 明细，目标约 84 dp；三成员约 140 dp。长名称、多轮和大字体自然增高，对勾保留 48 dp 触区。
4. CoreUiFlowTest 从完成组执行真实左滑手势，出现删除确认，取消后 Room 数据保留；删除背景图标不再存在。有效文字删除入口保留。
5. TrainingAwakeTest 验证 RESUMED 开启、STARTED 释放、返回 RESUMED 恢复、销毁释放且不再响应；设置持久化和重新读取、关闭状态快照恢复、旧快照缺字段默认开启均通过。
6. CoreUiFlowTest 验证默认训练编辑常亮、离页释放、通过设置关闭并重进后不启用、重新开启、结束训练释放、只读详情不启用、历史编辑启用及保存修改后释放。代码以 nullable 设置读取状态为门槛，读取完成前不启用窗口标志。用户仍可主动锁屏。
7. BackupRoundTripTest 经实际完整备份创建、校验及恢复，验证 trainingKeepScreenOn=false 保留；旧备份格式和 Room 迁移等既有回归通过。未把私人数据库或备份装入 APK。

首轮完成组高度断言受到 Robolectric 旧字体渲染影响，已改为原生渲染验证；数字检查修正了亚像素取整边界，未放宽字符完整性或触区要求。最终整套测试通过。

APK SHA-256：`76C9AF9C5AD3AB98AB5291832778FB0742E4A3B3D7388CC0DD0F9155BE6E1664`。

证书 SHA-256：`e3d0ea03d8122b987e7c014497a8a373049a020a59de7e5255af6f070b53b8dc`。

交付目录包含构建日志、测试 XML、Lint、数据校验、签名/权限、源文件哈希、验证 JSON 和 SHA256SUMS.txt。未提交或推送 Git。

当前执行模型 gpt-6.1-sol；推理强度配置未向本会话公开，未据此编造档位。
