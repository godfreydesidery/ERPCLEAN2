@echo off
setlocal
rem ===========================================================================
rem  OrbixERP database backup (pg_dump, custom format) - see dist\lan\BACKUPS.md
rem
rem    backup.cmd            run a backup now and wait for a key
rem    backup.cmd -DryRun    show what would happen, change nothing
rem    backup.cmd -Quiet     no console chatter, no pause (used by the scheduled task)
rem
rem  Exit code 0 = backup written, non-zero = failed (see backups\backup.log).
rem ===========================================================================
set "PAUSEAFTER=1"
for %%A in (%*) do (
  if /i "%%~A"=="-Quiet" set "PAUSEAFTER="
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0backup.ps1" %*
set "RC=%ERRORLEVEL%"
if defined PAUSEAFTER (
  echo.
  if not "%RC%"=="0" echo   BACKUP FAILED - exit code %RC%.
  pause
)
endlocal & exit /b %RC%
