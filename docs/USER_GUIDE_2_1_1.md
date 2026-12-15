# 训练·饮食 2.1.1 ｜ Google 表格连接说明

## 手机端

从「设置 → 数据与备份 → Google Sheets 同步」进入。「预设目标 · 健身饮食」表示应用只支持连接原有的这份表格。看到名称不代表已读取 Google 账号、文件或记录。

1. 目标下显示「尚未连接 Google 表格，当前记录只保存在本机」时，应用不会发送健身记录。点「首次连接说明」可查看本机安装包的信息。
2. 需要同步时点「连接 Google 表格」。确认范围后点「继续授权」。如果在这里取消，应用不会发起 Google 授权。
3. 选择对「健身饮食」有编辑权限的 Google 账号，同意授权，确认原表。第一次成功连接会在原表创建 8 个 FitLog 专页。原有其他页签保留。
4. 核验通过后才启用同步。首次连接不会批量补传历史。此后保存或修改记录会提交该日完整快照，其他日期可手动补传。照片和自由备注留在本机，云端保留已提交的历史版本。

## 暂时不登记应用

安装修订版不会开通 Google Cloud 或创建授权客户端。关闭同步不影响日常记录。需要把内容手动放进原表时，可按用途选择。

- 单日摘要可以在首页点「复制今日摘要」，再粘贴到「健身饮食」的普通工作表。
- 多日数据可以在「设置 → 数据与备份 → 数据表格导出」选日期范围，导出 XLSX 或 CSV。若要导入 Google 表格，请先核对导出字段和共享范围，保留原文件和已有页签。

这些操作需要手动执行，后续修改不会自动跟随。

## 开发者一次性配置

手机上选择账号不能代替应用登记。普通使用者只需按上面的步骤操作。自行维护此 APK 时，需由有权限的开发者为这份包名与签名创建 Android OAuth 客户端。相同包名和签名覆盖升级时可继续使用同一客户端。

1. 在 [Google Cloud 控制台](https://console.cloud.google.com/) 选择或创建 FitLog 项目，启用 [Sheets API](https://console.cloud.google.com/apis/library/sheets.googleapis.com) 和 [Picker API](https://console.cloud.google.com/apis/library/picker.googleapis.com)。本版通过系统选择器确认文件，通过 Sheets API 读写目标表格。
2. 在 Google Auth Platform 中配置应用信息和受众。外部测试模式下把实际使用的 Google 账号加入测试用户。数据访问只需 `https://www.googleapis.com/auth/drive.file`。
3. 在 [客户端](https://console.cloud.google.com/auth/clients) 中新建 Android 类型的 OAuth 客户端，填入以下参数。

| 字段 | 对应 2.1.0 和 2.1.1 的同签名 APK |
|---|---|
| 包名 | `com.fitlog.offline` |
| 签名证书 SHA-1 | 使用本机安装包的签名证书指纹 |

4. 在手机上重新尝试连接。应用直接通过 Google Play 服务授权，无需在手机上填写客户端密钥、上传服务账号 JSON 或另外注册 FitLog 账号。

## 常见提示

| 提示 | 检查方法 |
|---|---|
| 选完账号就返回，未获得授权结果 | 系统未返回有效授权结果，无法据此认定是手动取消。先核对客户端是否已登记、测试用户及 Google Play 服务状态 |
| Google 10 | 应用配置有误。对照「首次连接说明」核对 Android 客户端的包名及签名 SHA-1 |
| Google 7 或 15 | 网络错误或超时。检查手机连接 Google 的网络后重试 |
| Google 16 | 授权流程中断。此码本身不能判定由谁取消 |
| 未返回所选表格 | 确认授权并在 Google 的文件选择器中选择原文件。复制出来的同名文件有另一份 ID |
| HTTP 403 或 404 | 核对账号访问和编辑权限、目标文件及 Sheets API 启用状态 |

如需反馈，提供显示的错误码和发生阶段即可。请勿发送密码、验证码、令牌或服务账号私钥。

参考 [Android 的 Google 数据访问授权](https://developer.android.com/identity/authorization)、[Google Picker Android 接入](https://developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker)、[授权结果解析](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient) 和 [Google 状态码](https://developers.google.com/android/reference/com/google/android/gms/common/api/CommonStatusCodes)。
