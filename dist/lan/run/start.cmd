@echo off
setlocal
title OrbixERP - start

net session >nul 2>&1
if errorlevel 1 (
  echo Administrator rights are needed to start a Windows service.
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

if not exist "%SVC%" (
  echo ERROR  The service wrapper is missing from the resources folder.
  goto :done
)

sc query orbixerp >nul 2>&1
if errorlevel 1 (
  echo ERROR  The service is not registered yet. Run  run\install.cmd  first.
  goto :done
)

echo Starting OrbixERP...
"%SVC%" start
if errorlevel 1 (
  echo.
  echo ERROR  Windows refused to start the service. The reason will be in:
  echo        %RES%\..\logs\orbixerp-service.err.log
  goto :done
)

rem show-access.ps1 waits for a real answer before reporting success: Windows
rem reports "started" as soon as the process launches, which is not the same
rem thing as the application being up.
if exist "%RES%\show-access.ps1" (
  powershell -NoProfile -ExecutionPolicy Bypass -File "%RES%\show-access.ps1" -WaitForReady
) else (
  echo   Started.
)

:done
echo.
pause
endlocal
