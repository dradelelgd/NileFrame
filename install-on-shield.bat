@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
set "VER=1.1"
title NileFrame v%VER% - build and install on the Shield
set "T=[fd0c:8fff:88c6:a700:af81:b75:fcbf:6ee3]:5555"
set "APK=%~dp0out\NileFrame-v%VER%.apk"
set "LOG=%~dp0install-log.txt"
set "ADB=adb"
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
echo NileFrame install log > "%LOG%"
if exist "%APK%" del "%APK%"
call build.bat < nul
if not exist "%APK%" ( echo BUILD FAILED>>"%LOG%" & echo   Build failed. & pause & exit /b 1 )
"%ADB%" connect %T% >> "%LOG%" 2>&1
"%ADB%" -s %T% install -r "%APK%" >> "%LOG%" 2>&1
rem make NileFrame the screensaver
"%ADB%" -s %T% shell settings put secure screensaver_enabled 1 >> "%LOG%" 2>&1
"%ADB%" -s %T% shell settings put secure screensaver_components com.nileframe.tv/.PhotoDream >> "%LOG%" 2>&1
"%ADB%" -s %T% shell am start -n com.nileframe.tv/.MainActivity >> "%LOG%" 2>&1
echo ALL DONE>>"%LOG%"
echo.
echo   Finished - NileFrame is open on the TV.
pause
