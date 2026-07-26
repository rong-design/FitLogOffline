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
