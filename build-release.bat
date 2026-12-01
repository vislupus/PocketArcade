@echo off
rem One-click signed release build. Double-click it, or run "build-release.bat /nopause".
rem No questions: signing is set up by scripts\signing.ps1 (see the signing folder).
rem Result: dist\PocketArcade-<version>.apk, written only after the new APK passed every check.
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "RC=1"
set "APP_ID=com.vislupus.pocketarcade"

call "scripts\env.bat"
if errorlevel 1 goto :fail

if not defined APK_SIGNER goto :nosigner
if not exist "%APK_SIGNER%" goto :nosigner

echo === Preparing release signing ===
if exist "build\release-env.bat" del /q "build\release-env.bat"
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\signing.ps1"
if errorlevel 1 goto :nosigning
if not exist "build\release-env.bat" goto :nosigning
call "build\release-env.bat"
if not defined EXPECTED_CERT_SHA256 goto :nosigning
if not defined APP_VERSION goto :nosigning
set "OUT=dist\PocketArcade-%APP_VERSION%.apk"

set "APK=app\build\outputs\apk\release\app-release.apk"
if exist "%APK%" del /q "%APK%"
if exist "%APK%" goto :stale

echo === Building signed release ===
call gradlew.bat :app:assembleRelease --no-configuration-cache
if errorlevel 1 goto :fail
if not exist "%APK%" goto :noapk

echo === Verifying signature ===
call "%APK_SIGNER%" verify --verbose --print-certs "%APK%" > "%APK%.verify.txt" 2>&1
if errorlevel 1 goto :badsig
type "%APK%.verify.txt"
findstr /I /L /C:"Signer #1 certificate SHA-256 digest: %EXPECTED_CERT_SHA256%" "%APK%.verify.txt" >nul
if errorlevel 1 goto :wrongcert

echo === Checking package identity ===
for %%S in ("%APK_SIGNER%") do set "BUILD_TOOLS=%%~dpS"
if not exist "%BUILD_TOOLS%aapt2.exe" goto :noaapt
"%BUILD_TOOLS%aapt2.exe" dump badging "%APK%" > "%APK%.badging.txt" 2>&1
if errorlevel 1 goto :badapk
findstr /L /C:"package: name='%APP_ID%' " "%APK%.badging.txt"
if errorlevel 1 goto :wrongid
rem This app ships no native libraries, so one APK runs on every ABI. Stop if that ever changes unnoticed.
findstr /L /C:"native-code:" "%APK%.badging.txt" >nul
if not errorlevel 1 goto :native

if not exist "dist" mkdir "dist"
if not exist "dist" goto :fail
echo === SHA-256 of the APK ===
certutil -hashfile "%APK%" SHA256
if errorlevel 1 goto :fail
copy /y "%APK%" "%OUT%" >nul
if errorlevel 1 goto :fail
rem Builds before 1.3.0 used the generic name; keep only the named file.
if exist "dist\app-release.apk" del /q "dist\app-release.apk"
for %%F in ("%OUT%") do echo APK: %%~fF  [%%~zF bytes]
echo BUILD SUCCESS - signature and package identity verified. Runtime tests are separate.
set "RC=0"
goto :done

:nosigner
echo ERROR: apksigner.bat not found. Install Android SDK Build-Tools, or set APK_SIGNER in build-local.bat.
goto :fail
:nosigning
echo ERROR: Release signing could not be prepared - see the message above. Nothing was built.
goto :fail
:stale
echo ERROR: Could not delete the previous build output "%APK%". Is it open in another program?
goto :fail
:noapk
echo ERROR: Expected signed release APK not found at "%APK%". Check signing and variant.
goto :fail
:badsig
type "%APK%.verify.txt"
echo ERROR: apksigner could not verify the APK.
goto :fail
:wrongcert
echo ERROR: The release certificate does not match scripts\release-cert.sha256.
echo        This APK could not update an installed copy. Nothing was copied to dist.
goto :fail
:noaapt
echo ERROR: aapt2.exe not found next to apksigner in "%BUILD_TOOLS%".
goto :fail
:badapk
type "%APK%.badging.txt"
echo ERROR: aapt2 could not read the APK.
goto :fail
:wrongid
echo ERROR: The APK does not have the application ID %APP_ID%.
goto :fail
:native
echo ERROR: The APK unexpectedly contains native libraries. Review ABI packaging before releasing.
goto :fail

:fail
echo BUILD FAILED - review the output above. No new release was copied to dist.
set "RC=1"
:done
popd
if /I not "%~1"=="/nopause" pause
exit /b %RC%
