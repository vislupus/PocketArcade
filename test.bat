@echo off
rem Static checks and unit tests. No device needed.
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "RC=1"

call "scripts\env.bat"
if errorlevel 1 goto :fail
call gradlew.bat --version
if errorlevel 1 goto :fail
call gradlew.bat :app:lintDebug :app:testDebugUnitTest --no-configuration-cache
if errorlevel 1 goto :fail
echo CHECKS PASSED - lint report: app\build\reports\lint-results-debug.html
set "RC=0"
goto :done

:fail
echo CHECKS FAILED - review the output above.
set "RC=1"
:done
popd
if /I not "%~1"=="/nopause" pause
exit /b %RC%
