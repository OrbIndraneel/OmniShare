# OmniShare Android — Development Guide

## Prerequisites (Verified on Local Workstation)
- **Android SDK:** `D:\Android\Sdk` (`platforms/android-35`, `build-tools/35.0.0`, `platform-tools`)
- **JDK:** Corretto **JDK 21** (`C:\Program Files\Amazon Corretto\jdk21.0.12_8`) configured via `org.gradle.java.home` in `android/gradle.properties` (do not use JDK 25 with Gradle 8.14.3 / AGP 8.7.3)
- **Gradle:** `8.14.3` via `android/gradlew.bat`

## Local Setup
1. Ensure `android/local.properties` points to your SDK:
   ```properties
   sdk.dir=D\:\\Android\\Sdk
   ```
2. Build the debug APK:
   ```powershell
   cd d:\College\omnishare\android
   .\gradlew.bat assembleDebug
   ```
3. Run JVM unit tests:
   ```powershell
   .\gradlew.bat testDebugUnitTest
   ```
4. Install onto a connected device (`adb devices`):
   ```powershell
   D:\Android\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
   ```
