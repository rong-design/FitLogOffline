# 训练·饮食 2.1.2 验证报告

2026 年 12 月 15 日 · versionCode 17 · Room 9 · 备份格式 3

## 真实账号核验边界

- 只读核对了目标文件的共享信息，未读取训练单元格。
- 在用户电脑上使用原始 JSON，核对项目、服务账号 ID、邮箱、RSA 签名。使用只读 Sheets 范围换取 OAuth 短期令牌，获取「健身饮食」原文件的标题与 ID，二者一致。未以该账号写入数据，未在原表创建页签，未创建或更改密钥。
- 在手机上连接时，需原表编辑权限。使用者确认后才申请表格读写范围。此范围由同一服务账号的共享权限决定，App 固定目标文件，只向该 ID 构造 Sheets 请求。
- 按要求未使用真机和模拟器。实际设备的系统文件选择器、Android Keystore、网络环境、后台任务和端到端写入尚未验证。

## 本地验证

| 项目 | 结果 |
|---|---|
| 内置数据 | 30 个训练动作、65 种食材，62 种有钠数据，能量与宏量营养校验通过 |
| JVM、Room、Robolectric 和 Compose 主机测试 | 148 项，147 项通过，0 失败，0 错误，1 项跳过 |
| Android Lint | No issues found |
| Debug 组装 | com.fitlog.offline，2.1.2（17） |
| 签名和权限 | apksigner 验证通过，签名证书及权限清单与 2.1.1 一致 |
| 私钥检查 | 检查源码、APK 解包内容及交付目录，未检出实际密钥的关键片段和私钥 ID。APK 中未检出真实服务账号邮箱及旧个人授权客户端 |
| APK SHA-256 | `f006e2ea2c480aac0e003f3fa5dea29b925ba7d9b27c0d9accd487d006d0c2c3` |

### 授权和同步测试

- 使用运行时生成的 RSA 测试密钥核对 PKCS#8、RS256 签名、客户端邮箱、Google 令牌端点、有效期和授权范围。用测试拦截器验证 OAuth 成功、错误、异常响应及操作失效。拒绝损坏、过大或指向第三方令牌端点的 JSON。
- 测试固定文件目标、标题及表头核验。已有专页时原子创建并删除临时命名范围，模拟只读拒绝。复测整日快照、连续输入合并、删除与撤销、回执丢失及版本去重。
- 使用测试 AES 密钥验证凭据加密、重读、文件错配、密文篡改和解除后清除。旧版个人连接切换为暂停并保留旧队列。验证无有效凭据时无法开启、取消后无连接及无待发数据。
- 旧备份逐行比对所需的 专用旧版备份样本 不在下载目录，原有该项测试跳过。合成备份、往返和迁移测试通过。
- 第一轮检查暴露了界面异步加载时序、独立数据库测试与全局监听的生命周期冲突，以及 Compose 状态赋值的 Lint 问题。取消未连接时的常驻监听，独立数据库测试不启动全局应用，界面测试等待状态可见后再断言。账号展示改用与当前连接绑定的状态更新。

- 复跑中饮食复制预览出现一次等待超时。补充等待写入队列和撤销状态更新、两项来源数据及追加按钮，保留全天复制与撤销断言。显式结束主机测试应用的通知监听、后台任务及 Room 数据库后，最终测试 XML 中未再出现 CloseGuard 的数据库未关闭警告。

## 执行命令

```text
python -X utf8 -B scripts/validate_data.py
gradle testDebugUnitTest lintDebug assembleDebug --offline --continue --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process
apksigner verify --verbose --print-certs FitLogOffline-2.1.2-debug.apk
aapt dump badging FitLogOffline-2.1.2-debug.apk
aapt dump permissions FitLogOffline-2.1.2-debug.apk
```

构建日志、逐项测试 XML、签名、权限清单及 SHA256SUMS.txt 位于 artifacts/2.1.2。
