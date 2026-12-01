@echo off
rem Shared environment setup for the root scripts. Run from the project root (the callers pushd there).
rem Machine-specific paths belong in build-local.bat (see build-local.example.bat), not here.

set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
if exist "build-local.bat" call "build-local.bat"
if errorlevel 1 goto :env_fail

if not exist "%JAVA_HOME%\bin\java.exe" goto :env_nojdk
set "PATH=%JAVA_HOME%\bin;%PATH%"
"%JAVA_HOME%\bin\java.exe" -XshowSettings:properties -version 2>&1 | findstr /R /C:"java.specification.version = 21$" >nul
if errorlevel 1 goto :env_wrongjdk

rem Android SDK: explicit setting first, then the default Android Studio location.
if not defined ANDROID_HOME if defined ANDROID_SDK_ROOT set "ANDROID_HOME=%ANDROID_SDK_ROOT%"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME goto :env_nosdk
if not exist "%ANDROID_HOME%\platform-tools" goto :env_nosdk

if not defined ADB set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"

rem apksigner: an explicit APK_SIGNER wins; otherwise the newest installed build-tools that has one.
if defined APK_SIGNER goto :env_signer_done
for /f "delims=" %%D in ('dir /b /ad /o-n "%ANDROID_HOME%\build-tools" 2^>nul') do if not defined APK_SIGNER if exist "%ANDROID_HOME%\build-tools\%%D\apksigner.bat" set "APK_SIGNER=%ANDROID_HOME%\build-tools\%%D\apksigner.bat"
:env_signer_done

if not exist "gradlew.bat" goto :env_nogradlew
exit /b 0

:env_nojdk
echo ERROR: No JDK at "%JAVA_HOME%".
echo        Install Android Studio, or set JAVA_HOME to a JDK 21 in build-local.bat.
goto :env_fail
:env_wrongjdk
echo ERROR: This pinned build profile needs JDK 21 to run Gradle. Found:
"%JAVA_HOME%\bin\java.exe" -version
echo        Set JAVA_HOME to a JDK 21 in build-local.bat.
goto :env_fail
:env_nosdk
echo ERROR: Android SDK not found. Install it with Android Studio, or set ANDROID_HOME in build-local.bat.
goto :env_fail
:env_nogradlew
echo ERROR: gradlew.bat is missing from the project root.
goto :env_fail
:env_fail
exit /b 1
