@echo off
setlocal
title OrbixERP - stop

net session >nul 2>&1
if errorlevel 1 (
  echo Administrator rights are needed to stop a Windows service.
  echo Approve the prompt that appears...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath '%~f0' -Verb RunAs" >nul 2>&1
  exit /b
)

pushd "%~dp0..\resources" 2>nul
if errorlevel 1 (
  echo ERROR  Cannot find the 'resources' folder next to 'run'.
  goto :done
)
set "RES=%CD%"
popd
set "SVC=%RES%\orbixerp-service.exe"

sc query orbixerp >nul 2>&1
if errorlevel 1 (
  echo The service is not registered, so there is nothing to stop.
  goto :done
)

rem Anyone using the system right now will lose their current screen. Their saved
rem work is in the database and is not affected.
echo Stopping OrbixERP. Anyone signed in will be interrupted.
"%SVC%" stop
if errorlevel 1 (
  echo.
  echo ERROR  The service did not stop cleanly. Check Services in Windows.
  goto :done
)
echo.
echo   Stopped. It will start again by itself at the next Windows boot -
echo   use  run\uninstall.cmd  if you want it to stay off.

:done
echo.
pause
endlocal
