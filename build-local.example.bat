@echo off
rem Copy this file to build-local.bat and adjust. build-local.bat is ignored by Git.
rem Only non-secret, machine-specific values belong here. The release key and its passwords live in
rem the signing folder, which build-release.bat creates and fills by itself.

rem JDK 21 used to run Gradle (Android Studio's bundled runtime works):
rem set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"

rem Android SDK location, if it is not %LOCALAPPDATA%\Android\Sdk:
rem set "ANDROID_HOME=D:\Android\Sdk"

rem Pin a tested apksigner instead of "newest installed":
rem set "APK_SIGNER=%LOCALAPPDATA%\Android\Sdk\build-tools\35.0.0\apksigner.bat"

rem Keep the signing folder somewhere else than the project folder (absolute path):
rem set "POCKETARCADE_SIGNING_DIR=D:\Keys\PocketArcade"

rem Device for run-dev.bat / install-release.bat when several are connected (see: adb devices -l):
rem set "ANDROID_SERIAL=XXXXXXXX"
