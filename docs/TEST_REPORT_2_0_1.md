# FitLog 2.0.1 验证报告

日期：2026-10-29。versionName 2.0.1，versionCode 9，Room schema 8，备份格式 3。

## 最终结果

- 107 项 JVM / Robolectric / Compose 主机测试全部通过：0 失败、0 错误、0 跳过。
- 数据校验：OK exercises=30 foods=65 energy=kJ sodium=62/65 macro-check=passed。
- Lint：No issues found.；Debug 构建成功，最终构建耗时 5m 40s。
- APK v2 签名有效，证书与本目录上一版 2.0 交付一致；未新增 INTERNET 或 ACCESS_NETWORK_STATE 权限。
- 按用户要求未运行模拟器、真机、设备侧安装和操作测试。视觉精细度及设备实际体验仍以用户安装反馈为准。

## 七项修订及证据

1. 间歇按上一有效完成组计算，删除/恢复组和动作在事务内维护锚点，显示直接读取持久化时间。TrainingSessionTest 6 项覆盖普通组及超级组新增/删除/再新增、删除最近完成组、取消完成、时钟变化、页面模型重建。原使用现场的具体触发链未取得设备复现；本次以回归测试验证所要求的计时规则。
2. 删除底部重复添加动作与常驻保存文案。CoreUiFlowTest 验证仅一个添加入口、无“已保存到本机”。
3. 校验失败不进入写入重试队列；更正输入后仍需重新勾选，不自动执行旧请求。TrainingSessionTest 验证；SessionStateTest 保留存储失败后的严格顺序重试。
4. 移除独立步长区域，设置收进动作操作面板。CoreUiFlowTest 验证。
5. 重复动作标题替换为紧凑训练摘要；顶部名称长按打开完整展开、可滚动的操作面板。删除动作需确认并可撤销；没有下一动作时禁用组成超级组。CoreUiFlowTest 验证菜单操作。
6. 原附件为 format 2 / schema 7。校验和和原始记录数通过，仅缺失 6 个训练模板父记录和 5 个饮食模板父记录，共 29 条孤立明细。恢复仅在临时副本补齐已删除占位模板。UserLegacyBackupTest 逐行逐字段验证所有原始表记录不变，关联检查通过，再备份/恢复也通过。18 次训练、125 条训练动作、603 组、24 条轮次、111 条饮食、6 条体测原记录均保留。其他关联错误仍拒绝恢复并报告表与行。
7. 饮食克数改为紧凑直接输入及加减，输入区与按钮至少 48 dp 点击高度。普通宽度并排，窄屏/大字号分行，文字使用当前主题。CoreUiFlowTest 验证 48 dp、直接输入 150 g 和加至 160 g；连续加减使用既有通过长按测试的共享控件。

## 执行命令

```powershell
$env:JAVA_HOME='D:\AndroidToolchain\fitlog\jdk'
$env:ANDROID_SDK_ROOT='D:\AndroidToolchain\fitlog\sdk'
$env:GRADLE_USER_HOME='D:\AndroidToolchain\gradle-cache'
& D:\AndroidToolchain\fitlog\gradle-8.9\bin\gradle.bat testDebugUnitTest lintDebug assembleDebug --offline --no-daemon --max-workers=2 '-Pkotlin.compiler.execution.strategy=in-process'
```

## 文件校验

APK SHA-256：`D05DE4421AB1AFBF38B1A8AEE686B682264E4F171F497A3AEA5C0E66806757D5`。

原附件 SHA-256：`9DB7987A0E8AA2C13C7FCE8BE7E1E6D30DB6DDC451EA9B70542837B41941F0E1`，原文件未改动，未将个人数据打包进 APK。



最终源码摘要见 source-manifest.sha256，构建及测试记录见同目录文件。未提交或推送 Git。
