@echo off
setlocal enabledelayedexpansion
title OrbixERP - install

rem ===========================================================================
rem  Who may reach this server, at the Windows Firewall.
rem
rem  "any" is the setting for a server people reach over the internet by its
rem  public address, which is what this build is set up for. On AWS the instance
rem  Security Group is then the gate that actually decides who gets through.
rem
rem  To restrict it to your own networks instead, use:
rem    set "ALLOWFROM=LocalSubnet,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16"
rem ===========================================================================
set "ALLOWFROM=any"

net session >nul 2>&1
if errorlevel 1 (
  echo Administrator rights are needed to register a Windows service.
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
set "CFG=%RES%\orbixerp-service.xml"
set "JAR=%RES%\orbixerp.jar"
set "ENVF=%RES%\.env"
set "INFO=%RES%\show-access.ps1"

for %%F in ("%SVC%" "%CFG%" "%JAR%" "%ENVF%") do (
  if not exist %%F (
    echo ERROR  Missing file: %%~F
    echo        resources must hold the wrapper, its .xml, the jar and .env.
    goto :done
  )
)

rem --- Java -------------------------------------------------------------------
rem The service runs as LocalSystem, which never sees a JAVA_HOME set only for
rem your own account. Reading the machine-wide value from the registry here turns
rem the most common failure - "service started and then stopped", with nothing
rem useful logged - into a message that says what to do about it.
set "MJH="
for /f "tokens=2,*" %%a in ('reg query "HKLM\SYSTEM\CurrentControlSet\Control\Session Manager\Environment" /v JAVA_HOME 2^>nul ^| findstr /i "JAVA_HOME"') do set "MJH=%%b"

if not defined MJH goto :nojava
if not exist "%MJH%\bin\java.exe" goto :nojava
echo Java for the machine: %MJH%

rem --- Key for saved email and SMS account passwords ---------------------------
rem Adds ERP_SECRETS_KEY to .env when it has none, and never replaces one. Re-running
rem install.cmd is enough to add it to an older installation.
if exist "%~dp0ensure-secret-key.ps1" (
  powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0ensure-secret-key.ps1" -EnvFile "%ENVF%"
  if errorlevel 1 echo WARNING  ERP_SECRETS_KEY was not added. Email and SMS account passwords cannot be saved.
)

rem --- Nightly backup task ---------------------------------------------------
rem Runs before the service step on purpose: WinSW refuses to "install" a service that
rem already exists, and re-running install.cmd must still refresh this task. /F makes
rem the call overwrite any earlier copy, so no uninstall is ever needed first.
rem Runs as SYSTEM, the same account as the service, so it can read resources\.env.
set "BK=%~dp0backup.cmd"
if exist "!BK!" (
  schtasks /Create /F /TN "OrbixERP Backup" /SC DAILY /ST 01:30 /RU SYSTEM /RL HIGHEST /TR "\"!BK!\" -Quiet" >nul
  if errorlevel 1 (
    echo WARNING  The nightly backup task could not be created. Run run\backup.cmd by hand or retry.
  ) else (
    echo Nightly database backup scheduled: every day at 01:30  ^(task "OrbixERP Backup"^).
  )
) else (
  echo WARNING  run\backup.cmd is missing - no nightly backup was scheduled.
)

rem --- Register ---------------------------------------------------------------
echo.
echo Registering the OrbixERP service...
"%SVC%" install
if errorlevel 1 (
  echo.
  echo ERROR  The service could not be registered ^(if it is already installed this is expected^).
  goto :done
)

rem --- Firewall ---------------------------------------------------------------
rem show-access.ps1 -PortOnly is the single place .env is parsed. Doing this with
rem an inline PowerShell one-liner did NOT work: inside a for /f the pipe must be
rem written ^| and the caret reached PowerShell as a literal argument, so the
rem command failed and the port silently fell back to the default - which would
rem have opened the wrong port the moment anyone changed it.
set "PORT=8081"
if exist "%INFO%" (
  for /f "usebackq delims=" %%p in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%INFO%" -PortOnly`) do set "PORT=%%p"
)

rem profile=any matters on a cloud server: Windows classifies its network as
rem Public, so a rule limited to the private and domain profiles would sit there
rem doing nothing while every connection is refused.
echo Opening TCP !PORT! in Windows Firewall (from: %ALLOWFROM%)...
netsh advfirewall firewall delete rule name="OrbixERP" >nul 2>&1
netsh advfirewall firewall add rule name="OrbixERP" dir=in action=allow protocol=TCP localport=!PORT! profile=any remoteip=%ALLOWFROM% >nul
if errorlevel 1 echo WARNING  The firewall rule was not added. Other machines will not reach this one.

echo.
echo   Installed. It will start by itself whenever Windows boots.
echo.
echo   Next: open  resources\.env  and set the database details,
echo         then run  run\start.cmd
if exist "%INFO%" powershell -NoProfile -ExecutionPolicy Bypass -File "%INFO%"
goto :done

:nojava
echo.
echo ERROR  JAVA_HOME is not set for the whole machine, so the service would
echo        fail to start. A JAVA_HOME set only for your own account is not
echo        enough - the service runs as LocalSystem.
echo.
set "FJ="
for /f "delims=" %%p in ('where java 2^>nul') do if not defined FJ set "FJ=%%~dpp"
if defined FJ (
  set "FJ=!FJ:~0,-1!"
  for %%d in ("!FJ!") do set "FOUNDJAVA=%%~dpd"
  set "FOUNDJAVA=!FOUNDJAVA:~0,-1!"
  echo        Java appears to be installed here:
  echo            !FOUNDJAVA!
  echo.
  echo        Run this once in an administrator Command Prompt, then run
  echo        install.cmd again:
  echo            setx /M JAVA_HOME "!FOUNDJAVA!"
) else (
  echo        No Java was found on the PATH either. Install a Java 21 runtime
  echo        ^(Eclipse Temurin 21 is a good choice^), then run:
  echo            setx /M JAVA_HOME "C:\Program Files\Eclipse Adoptium\jdk-21"
)
echo.
echo        Nothing has been installed.

:done
echo.
pause
endlocal
