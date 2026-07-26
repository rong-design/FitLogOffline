# 测试报告

2026-07-25 全量 `testDebugUnitTest`：55 项通过，0 失败，0 跳过。

覆盖范围：

- 训练量、单双边、自重/辅助负荷、Epley + Brzycki 综合 1RM、有效组、营养缩放、体重趋势。
- 首组不计休息、跨动作休息计时、完成训练持久编辑、训练级联删除、多轮组汇总、自重动作全路径清除重量、餐次事务改名、食材独立复制与今日摘要默认隐私规则。
- CSV BOM/转义与 19 工作表 XLSX OOXML/数值单元格；动作数据库全部 32 个字段及自重/负重标志、食材数据库全部 34 个字段。
- Room 建库、搜索分页、软/硬删除、快照、训练复制、动作上次表现与历史最佳聚合、自动休息计时、负重动作体重快照、全天/单餐饮食复制及覆盖撤销、模板内容增删排序编辑、日报和身体恢复记录。
- 使用导出的 v1 schema 创建数据库并执行 v1→v2→v3→v4→v5→v6 连续迁移验证；v6 只替换主数据与内置模板，不改写训练、饮食历史快照。
- 数据库 17 张业务表、DataStore 设置和数据库引用照片的完整备份→清空→恢复往返；备份格式/schema/逐表记录数校验及篡改备份拒绝。
- Robolectric Compose UI：训练部位选择、组记录、已结束训练只读详情、饮食连续添加、身体/设置核心流程及自定义动作/食材流程。

`scripts/validate_data.py`：30 个动作、65 种食材，数量、ID/名称唯一性、必填字段、能量/宏量营养一致性及营养范围通过；65 种食材中 62 种含钠数据，3 种品牌/配方蛋白粉按规则保留空值。

`scripts/generate_performance_data.py`：800 动作、1,000 食材、2,000 训练、50,000 训练组、50,000 饮食条目、2,000 身体记录，跨度 1,825 天；最终本机 100 次平均查询：Dashboard 0.131 ms、动作搜索 0.124 ms、训练汇总 0.115 ms。

最终 `testDebugUnitTest lintDebug assembleDebug --no-daemon` 成功，57 项 Gradle 任务完成；Lint 为 `No issues found.`。Debug APK 为 18,850,970 字节，SHA-256 为 `EF425B3A49D19E7D39CC62486918C728C57908A50DE8C196FE0DA91AFD771E17`，APK Signature Scheme v2 校验通过。包名保持 `com.fitlog.offline`，版本为 `1.4.0`（versionCode 4），合并 Manifest 无 `INTERNET` 或 `ACCESS_NETWORK_STATE` 权限。
