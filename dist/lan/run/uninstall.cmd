@echo off
setlocal
title OrbixERP - uninstall

net session >nul 2>&1
if errorlevel 1 (
  echo Administrator rights are needed to remove a Windows service.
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
  echo The service is not registered. Removing the firewall rule anyway.
  netsh advfirewall firewall delete rule name="OrbixERP" >nul 2>&1
  schtasks /Delete /F /TN "OrbixERP Backup" >nul 2>&1
  goto :done
)

rem This removes the Windows service registration only. It does NOT touch the
rem PostgreSQL database - every invoice, customer and stock record stays exactly
rem where it is, and re-running install.cmd picks up right where this left off.
echo Removing the OrbixERP service.
echo Your database is not touched - no business data is deleted.
echo.

"%SVC%" stop >nul 2>&1
"%SVC%" uninstall
if errorlevel 1 (
  echo.
  echo ERROR  The service could not be removed. Check Services in Windows.
  goto :done
)

netsh advfirewall firewall delete rule name="OrbixERP" >nul 2>&1
schtasks /Delete /F /TN "OrbixERP Backup" >nul 2>&1

echo.
echo   Removed, along with its firewall rule and the nightly backup task.
echo   Existing backups in the backups folder are kept.
echo   This folder, the .env and the logs are all still here -
echo   run\install.cmd puts it back.

:done
echo.
pause
endlocal
