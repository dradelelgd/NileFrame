@echo off
setlocal
title NileFrame - remove from the Shield
set "T=[fd0c:8fff:88c6:a700:af81:b75:fcbf:6ee3]:5555"
set "ADB=adb"
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
"%ADB%" connect %T%
"%ADB%" -s %T% shell settings delete secure screensaver_components
"%ADB%" -s %T% uninstall com.nileframe.tv
echo   NileFrame removed. The Shield is back to its normal screensaver.
pause
