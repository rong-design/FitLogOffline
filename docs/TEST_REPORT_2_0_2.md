# FitLog 2.0.2 验证报告

2026-10-29；versionName 2.0.2，versionCode 10；Room schema 8、备份格式 3。

## 验证结果

- 109 项 JVM/Robolectric/Compose 主机测试：0 失败、0 错误、0 跳过。
- Lint：No issues found.。Debug 最终构建成功，耗时 5m 46s。
- 数据校验：OK exercises=30 foods=65 energy=kJ sodium=62/65 macro-check=passed。
- APK v2 签名有效，与 2.0.1 使用相同证书。无 INTERNET / ACCESS_NETWORK_STATE 权限。
- 按要求不进行模拟器、真机或设备侧测试。主机布局验证不等于设备视觉验收。

## 三项需求及证据

1. **页面统一高度**：外层页面容器 fillMaxSize，并消费外层系统栏边距；训练列表内层 Scaffold 关闭重复边距。五个主页面、设置和训练工作台复用以首页为基准的 PageHeader，标题/副标题占位一致，适应实际字体行高。设置保留底部导航，使可用区域同高。CoreUiFlowTest.allPagesAndSettingsShareHomeViewportAndHeaderHeight 比较首页与训练、饮食、身体、分析的实际页面边界、页头顶部及高度；覆盖身体测量/恢复/照片三个标签和全部六个设置分组。训练工作台在完整操作流程中也比对首页区域。内容仍正常滚动，确认弹窗保持适合内容的尺寸。
2. **训练记录右滑确认删除**：右滑超过阈值只设置待确认记录，取消/关闭不删除，点击确认才调用事务删除，成功后仍可撤销。确认框显示日期、名称及删除范围；失败保留提示、可重试。CoreUiFlowTest.rightSwipeRequiresConfirmationAndCancelPreservesWorkout 实际执行右滑、验证数据库仍存在、取消、再次右滑确认、验证删除、撤销恢复。
3. **克数置于食材后方**：食材名称和紧凑克数控件固定在同一 Row；删除原按宽度另起行的分支，缩小卡片上下内边距。加减保留 48 dp 触摸目标，可直接输入；名称点击编辑、长按或左滑确认删除。CoreUiFlowTest 完整流程验证克数边界位于名称右侧且垂直范围重叠，输入 150 g、加到 160 g、输入点击高度至少 48 dp。

既有间歇、保存队列、备份恢复、统计与导出测试全部通过。未增加依赖或改动业务数据库结构。

## 构建命令

```powershell
$env:JAVA_HOME='D:\AndroidToolchain\fitlog\jdk'
$env:ANDROID_SDK_ROOT='D:\AndroidToolchain\fitlog\sdk'
$env:GRADLE_USER_HOME='D:\AndroidToolchain\gradle-cache'
& D:\AndroidToolchain\fitlog\gradle-8.9\bin\gradle.bat testDebugUnitTest lintDebug assembleDebug --offline --no-daemon --max-workers=2 '-Pkotlin.compiler.execution.strategy=in-process'
```

APK SHA-256：`5DB60D664D378D065EB4C0C298FEBF5AA6BD3F25360302EB0D4B1E8224CAB698`。



构建、测试、Lint、签名与权限证据随 APK 保存在 artifacts/2.0.2。未提交或推送 Git。
