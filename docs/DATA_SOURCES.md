# 数据来源

内置主数据来自用户提供的 `fitlog_07-25.xlsx`，整理日期为 2026-07-25，包含 30 个动作和 65 种食材。食材统一采用每 100g 可食部、生重口径；能量由原表 kcal 按 `1 kcal = 4.184 kJ` 转换，TSV 直接保存 kJ，Room 内部再换算为 kcal 以兼容已有计算和历史快照。

宏量营养以原表为基准，并使用蛋白质/碳水 4 kcal/g、脂肪 9 kcal/g 做容差校验；食物特异 Atwater 系数、膳食纤维和四舍五入可造成小幅差异。换算系数参考 [NIST SI 换算指南](https://www.nist.gov/pml/special-publication-811/nist-guide-si-appendix-b-conversion-factors/nist-guide-si-appendix-b8)，钠参考《中国食物成分表》常用公开值与 [USDA FoodData Central](https://fdc.nal.usda.gov/download-datasets/) 的基础食物/SR Legacy 数据交叉核对。乳清蛋白粉两种口味和豌豆蛋白粉属于品牌/配方型产品，原表未提供钠，数据库保留 `NULL`，应以用户手中包装标签为准。

数据生成与校验会拒绝重复 ID/名称、缺失必填字段、超范围营养值、宏量营养与能量明显冲突，以及食盐钠值等关键异常。食物品种、产地、肥瘦、含水量和加工方式都会影响实际数值，本数据只用于个人记录估算，不作为医疗建议。

动作名称、肌群、器械、单侧/自重/负重和记录类型以用户表格为准；应用所需但表中没有的动作模式、拼音和安全提示在生成脚本中补齐。
