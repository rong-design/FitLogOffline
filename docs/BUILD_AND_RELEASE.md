# 构建与发布

环境：JDK 21，Android SDK Platform/Build Tools 35，Gradle 8.9，AGP 8.7.3，Kotlin 2.0.21。源码目标 JVM 17，最低 Android 8.0/API 26。

```powershell
$env:JAVA_HOME='D:\AndroidToolchain\fitlog\jdk'
$env:ANDROID_SDK_ROOT='D:\AndroidToolchain\fitlog\sdk'
$env:GRADLE_USER_HOME='D:\AndroidToolchain\gradle-cache'
./gradlew clean
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

若 Gradle Wrapper 首次下载受网络限制，可直接运行 `D:\AndroidToolchain\fitlog\gradle-8.9\bin\gradle.bat` 执行同名任务。Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。正式发布需自行生成独立签名密钥，密钥和密码不得提交仓库。

## 2.0 历史交付

发布候选包位于 artifacts/2.0/FitLogOffline-2.0-debug.apk，版本 2.0（8），保留现有包名与 Debug 签名。APK 摘要见 verification.json 和 SHA256SUMS.txt。按用户要求没有设备端验证。

## 2.1.0

应用 ID com.fitlog.offline，versionCode 15。Google 授权依赖签名证书注册。详见 [使用说明](USER_GUIDE_2_1_0.md)。

## 2.1.2

应用 ID com.fitlog.offline，versionCode 17。保留原签名覆盖升级。此版本的授权已切换至用户提供的服务账号 JSON。构建无需任何 Google 私钥或 Android OAuth 客户端。签名和权限检查以 2.1.1 为基线。见 [连接说明](USER_GUIDE_2_1_2.md)。

### 从源码构建 2.1.2

仓库不含个人表格 ID 和授权文件。默认构建可离线使用，未配置目标时无法启用同步。若需要同步，在项目根目录的 local.properties 增加以下一行，将示例值替换为自己「健身饮食」表格链接中 /d/ 与下一个斜杠之间的 ID。

```properties
fitlog.sheetsId=YOUR_SPREADSHEET_ID_HERE
```

运行 Gradle 时也可用 -Pfitlog.sheetsId 指定，优先于 local.properties。表格 ID 会编入安装包，公开分发前应清空此项。签名私钥、服务账号 JSON 和访问令牌均不应写进构建配置。手机端在设置中单独导入授权文件。目标与本机凭据绑定，请避免用空配置或不同目标的版本覆盖正在同步的安装包。

UserLegacyBackupTest 使用特定的旧版备份样本，需要时用环境变量 FITLOG_LEGACY_BACKUP 指向本机文件。未提供时跳过该项，仓库不分发用户备份。
