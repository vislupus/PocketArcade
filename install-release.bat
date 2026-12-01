@echo off
rem Installs the newest dist\PocketArcade-<version>.apk over the existing app, keeping its data
rem ("adb install -r").
rem Never uninstalls and never clears data. A signature or version mismatch stops with adb's message.
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "RC=1"

call "scripts\env.bat"
if errorlevel 1 goto :fail
if not exist "%ADB%" goto :noadb
set "APK="
for /f "delims=" %%F in ('dir /b /a-d /o-d "dist\PocketArcade-*.apk" 2^>nul') do if not defined APK set "APK=dist\%%F"
if not defined APK goto :noapk

set "SERIAL="
set "COUNT=0"
if defined ANDROID_SERIAL set "SERIAL=%ANDROID_SERIAL%"
if defined SERIAL goto :install
for /f "skip=1 tokens=1,2" %%A in ('""%ADB%" devices"') do if "%%B"=="device" (set /a COUNT+=1 & set "SERIAL=%%A")
if not "%COUNT%"=="1" goto :nodevice

:install
echo === Installing %APK% on %SERIAL% ===
"%ADB%" -s %SERIAL% install -r "%APK%"
if errorlevel 1 goto :installfail
echo INSTALLED on %SERIAL%
set "RC=0"
goto :done

:noadb
echo ERROR: adb not found at "%ADB%". Install Android SDK Platform-Tools.
goto :fail
:noapk
echo ERROR: No dist\PocketArcade-*.apk found. Run build-release.bat first.
goto :fail
:nodevice
echo ERROR: Expected exactly one ready device, found %COUNT%.
"%ADB%" devices -l
echo With several devices, set ANDROID_SERIAL in build-local.bat.
goto :fail
:installfail
echo ERROR: Installation failed. If adb reports a signature mismatch, a version downgrade or an
echo        incompatible update, do NOT uninstall the app to get past it: that deletes its data.
goto :fail
:fail
echo INSTALL FAILED - review the output above.
set "RC=1"
:done
popd
if /I not "%~1"=="/nopause" pause
exit /b %RC%
