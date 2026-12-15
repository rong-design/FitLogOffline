# 训练·饮食 2.1.1 验证报告

2026 年 12 月 15 日 · versionCode 16 · Room 9 · 备份格式 3

## 校验结果

| 检查 | 结果 |
|---|---|
| 内置数据 | 30 个动作，65 种食材，62 种有钠数据，能量和宏量营养校验通过 |
| JVM、Room、Robolectric、Compose 主机测试 | 共 145 项，144 项通过，0 失败，0 错误，1 项跳过 |
| Android Lint | No issues found |
| Debug 构建 | 成功，包名 com.fitlog.offline，版本 2.1.1（16） |
| APK | apksigner 验证通过，与 2.1.0 的证书 SHA-256 一致，权限清单相同 |
| 签名 SHA-1 | 使用本机安装包的签名证书指纹 |
| APK SHA-256 | `abd9a27463b0bbfce0aaae99b644f87c46697a3d3b2c703dd3f5a9eb11a80988` |

## 本次检查

- 首次打开同步页，以本机状态和预设文件名区分连接与未连接。点击「首次连接说明」可核对包名。只有点击连接按钮才展示上传范围。取消确认后，本地没有建立连接或新增待发任务。
- 使用合成的授权结果检查 Google 授权窗口关闭、启动异常、具体错误码、Google Play 服务、网络和表格权限等提示。授权结果缺少有效令牌、文件范围或准确的文件 ID 时拒绝连接。错误提示不展示原始异常中的账号或私密信息。
- 检查交互授权使用单文件权限和指定文件选择器。后台刷新无需弹出文件选择器。只有连接成功且同步开启时，后续保存才会进入自动同步。
- 首轮全量测试中，Robolectric 重置数据库时，额外启动的全局监听仍在访问测试连接，导致一项训练测试报错。隔离使用内存库的 TrainingSessionTest 后重跑全部测试，保留全部训练断言。
- 唯一跳过项为 UserLegacyBackupTest 的用户旧备份逐行比对。原下载位置没有 `专用旧版备份样本`。合成旧备份恢复、往返和迁移测试通过。

## 适用范围

本次使用本机 JVM 和 Robolectric，未使用模拟器或真机，未连接个人 Google 账号，未新增或改动 Google Cloud 配置，未读写真实表格。2.1.0 的通用提示没有保留本次手机授权失败的具体原因。安装修订版不会自动完成 Google 的应用登记。实际授权、选择原文件、首次建页和联网写入均待配置后验证。

## 复核方法

```text
python -X utf8 -B scripts/validate_data.py
gradle testDebugUnitTest lintDebug assembleDebug --offline --continue --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process
apksigner verify --verbose --print-certs FitLogOffline-2.1.1-debug.apk
aapt dump badging FitLogOffline-2.1.1-debug.apk
aapt dump permissions FitLogOffline-2.1.1-debug.apk
```

构建日志、测试 XML、清单、签名和 SHA256SUMS.txt 随 APK 保存在 artifacts/2.1.1 下。
