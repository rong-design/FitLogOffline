# FitLog 2.0.4 验证报告

2026-10-30；versionName 2.0.4 / versionCode 12；Room schema 8，备份格式 3。

## 最终验证

- 119 项 JVM/Robolectric/Compose 主机测试：0 失败、0 错误、0 跳过。
- 数据校验：OK exercises=30 foods=65 energy=kJ sodium=62/65 macro-check=passed。
- Lint：No issues found.；最终完整构建成功（3m 14s）。
- APK v2 签名有效，与 2.0.3 相同证书；无 INTERNET、ACCESS_NETWORK_STATE 权限。
- 按要求未进行模拟器、真机或设备侧测试。主机布局验证不等于设备视觉验收。

## 需求覆盖

1. 截图所示训练历史详情：移除固定 520 dp 内容区，改为受可用屏幕约束的宽面板；记录区使用 weight 分配剩余高度并独立滚动，关闭及底部修改/模板操作保持可见。普通动作名称只显示一次，各组紧凑显示，超级组逐成员呈现，多轮记录完整保留。
2. WorkoutHistoryUiTest 使用 Native Graphics、320×480 小窗口、36 条训练组数据，验证普通字号下前四组可见、动作名称不重复；1.8 倍字体下仍可滚到最后一组超级组，内容不覆盖底部操作区，关闭、修改、模板操作可点击。既有自重、单侧及长名称排版和核心 UI 流程回归通过。
3. CoreUiFlowTest.quickFoodCopyUsesWholeDayAndPastDayCopiesToToday：昨天早餐/午餐 101g/102g，前天早餐/午餐 201g/202g；今日入口显示昨天→今天·全天，追加后同时包含两餐并可撤销；过去日期入口显示复制到今天、来源为前天全天，复制后今天为 201g/202g，源记录保持不变。测试通过真实页面点击、预览及 Room 记录比对验证。
4. 备份、迁移、计时、排序、营养与导出等既有回归通过；私人备份未内置 APK。

开发中修正了测试的数据库排序假设，并使用 LazyColumn 的滚动定位处理尚未组合的按钮；最终整套测试通过。没有修改业务数据顺序来迎合测试。

APK SHA-256：`1B1969407D866FF379414BB6737E13864A48F1FD3D79017193D3DE1BB6B4FF74`。

证书 SHA-256：`e3d0ea03d8122b987e7c014497a8a373049a020a59de7e5255af6f070b53b8dc`。

构建日志、测试 XML、数据校验、Lint、签名/权限、源文件哈希与交付校验单位于 artifacts/2.0.4。
本次会话模型 gpt-6.1-sol，推理强度 high；未提交或推送 Git。
