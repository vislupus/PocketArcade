@echo off
rem Builds the debug variant, installs it on one connected device or emulator and starts it.
rem The debug build has its own application ID, so it never touches the installed release or its data.
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "RC=1"
set "DEBUG_ID=com.vislupus.pocketarcade.debug"
set "LAUNCHER=com.vislupus.pocketarcade.MainActivity"

call "scripts\env.bat"
if errorlevel 1 goto :fail
if not exist "%ADB%" goto :noadb

call :pick_device
if errorlevel 1 goto :fail

echo === Building debug ===
call gradlew.bat :app:assembleDebug --no-configuration-cache
if errorlevel 1 goto :fail
set "APK=app\build\outputs\apk\debug\app-debug.apk"
if not exist "%APK%" goto :noapk

echo === Installing on %SERIAL% ===
"%ADB%" -s %SERIAL% install -r "%APK%"
if errorlevel 1 goto :fail
"%ADB%" -s %SERIAL% shell am start -n %DEBUG_ID%/%LAUNCHER%
if errorlevel 1 goto :fail
echo STARTED %DEBUG_ID% on %SERIAL%
set "RC=0"
goto :done

:pick_device
set "SERIAL="
set "COUNT=0"
if defined ANDROID_SERIAL set "SERIAL=%ANDROID_SERIAL%"
if defined SERIAL exit /b 0
for /f "skip=1 tokens=1,2" %%A in ('""%ADB%" devices"') do if "%%B"=="device" (set /a COUNT+=1 & set "SERIAL=%%A")
if "%COUNT%"=="1" exit /b 0
echo ERROR: Expected exactly one ready device, found %COUNT%.
"%ADB%" devices -l
echo Connect a phone with USB debugging enabled or start an emulator from Android Studio.
echo With several devices, set ANDROID_SERIAL in build-local.bat.
exit /b 1

:noadb
echo ERROR: adb not found at "%ADB%". Install Android SDK Platform-Tools.
goto :fail
:noapk
echo ERROR: Debug APK not found at "%APK%".
goto :fail
:fail
echo RUN FAILED - review the output above.
set "RC=1"
:done
popd
if /I not "%~1"=="/nopause" pause
exit /b %RC%
