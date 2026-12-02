; OrbixPOS Windows installer (Inno Setup 6).
;
; Built by dist\build-pos-installer.ps1 from the release zip that dist\build-pos.ps1 makes, so
; the setup.exe installs exactly the files of the zip of the same version. Do not compile this
; by hand; the script passes the defines below.
;
;   AppVersion         1.15.0+38   (pubspec version, shown to people)
;   AppVersionNumeric  1.15.0.38   (Windows file version)
;   SourceDir          the unzipped release (pos_app.exe, data\, Docs\, README.txt, ...)
;   OutputDir          where OrbixPOS-<version>-setup.exe is written
;   IconFile           pos_app\windows\runner\resources\app_icon.ico
;
; Behaviour, in one place:
; - Installs for the current Windows user by default (no admin rights needed), into
;   %LOCALAPPDATA%\Programs\OrbixPOS; "Install for all users" puts it in Program Files.
; - The AppId never changes: running a newer (or older) setup.exe replaces the installed version
;   in place. Nobody uninstalls first, and nobody chooses a folder.
; - The first time it runs on a till that was set up from the zip, it finds that copy through
;   its shortcut (desktop or Start menu) or at C:\OrbixPOS and installs over it, in the same
;   folder, so the old copy is replaced rather than left beside the new one. Old desktop
;   shortcuts to it are replaced by the one "OrbixPOS" shortcut.
; - Never touches the till's settings (%APPDATA%\net.otapp\Orbix POS) unless the person ticks
;   "Reset this till's settings", and even then only renames the folder, so nothing is lost.
; - Never touches the certs\ folder beside pos_app.exe (extra trusted certificates).
; - Refuses to install or uninstall while OrbixPOS is open.

#ifndef AppVersion
  #error AppVersion is not defined. Build with dist\build-pos-installer.ps1.
#endif

[Setup]
; Fixed for the life of the product. Changing it makes Windows see a different app.
AppId={{66B2D529-16CE-4AF4-9626-BF1B563BCB51}
AppName=OrbixPOS
AppVersion={#AppVersion}
AppVerName=OrbixPOS {#AppVersion}
AppPublisher=Orbix Systems
; An upgrade reuses the folder of the installed version (Inno's UsePreviousAppDir); a first
; install over a zip copy uses that copy's folder (see DefaultDir below).
DefaultDirName={code:DefaultDir}
DefaultGroupName=OrbixPOS
DisableDirPage=yes
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
; The reset choice must be made fresh every time, never remembered from the last install.
UsePreviousTasks=no
OutputDir={#OutputDir}
OutputBaseFilename=OrbixPOS-{#AppVersion}-setup
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\pos_app.exe
UninstallDisplayName=OrbixPOS
VersionInfoVersion={#AppVersionNumeric}
VersionInfoProductVersion={#AppVersionNumeric}
VersionInfoProductTextVersion={#AppVersion}
VersionInfoDescription=OrbixPOS setup
WizardStyle=modern
Compression=lzma2
SolidCompression=yes
CloseApplications=no

[Tasks]
Name: "desktopicon"; Description: "Put an OrbixPOS shortcut on the desktop"
Name: "resetsettings"; Description: "Reset this till's settings (server address, printers, saved sign-in). Only if OrbixPOS will not start or must be set up again."; Flags: unchecked

[InstallDelete]
; Parts that are replaced whole on every version, so a file an older version had cannot linger.
Type: filesandordirs; Name: "{app}\data"
Type: filesandordirs; Name: "{app}\Docs"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\OrbixPOS"; Filename: "{app}\pos_app.exe"; WorkingDir: "{app}"
Name: "{autoprograms}\OrbixPOS User Manual"; Filename: "{app}\Docs\OrbixPOS-User-Manual.docx"
Name: "{autoprograms}\OrbixPOS Setup Guide"; Filename: "{app}\README.txt"
Name: "{autodesktop}\OrbixPOS"; Filename: "{app}\pos_app.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\pos_app.exe"; WorkingDir: "{app}"; Description: "Start OrbixPOS now"; Flags: nowait postinstall skipifsilent

[Code]
const
  CRLF = #13#10;
  VcRuntimeKey = 'SOFTWARE\Microsoft\VisualStudio\14.0\VC\Runtimes\x64';
  VcRuntimeUrl = 'https://aka.ms/vs/17/release/vc_redist.x64.exe';

var
  ZipCopyDir: String;

{ ---- Finding a copy installed from the zip (before the installer existed) ---- }

function ShortcutTarget(const Lnk: String): String;
var
  Shell, Link: Variant;
begin
  Result := '';
  try
    Shell := CreateOleObject('WScript.Shell');
    Link := Shell.CreateShortcut(Lnk);
    Result := Link.TargetPath;
  except
    Log('Could not read shortcut ' + Lnk + ': ' + GetExceptionMessage);
  end;
end;

function IsPosExe(const Path: String): Boolean;
begin
  Result := (CompareText(ExtractFileName(Path), 'pos_app.exe') = 0) and FileExists(Path);
end;

{ Looks through the .lnk files in Dir (and Depth levels of subfolders) for one that starts a
  pos_app.exe that still exists; sets ZipCopyDir to that exe's folder. }
procedure FindZipCopy(const Dir: String; Depth: Integer);
var
  Rec: TFindRec;
  Target: String;
begin
  if (ZipCopyDir <> '') or (Dir = '') then Exit;
  if FindFirst(AddBackslash(Dir) + '*', Rec) then
  try
    repeat
      if (Rec.Name <> '.') and (Rec.Name <> '..') then
      begin
        if (Rec.Attributes and FILE_ATTRIBUTE_DIRECTORY) <> 0 then
        begin
          if Depth > 0 then FindZipCopy(AddBackslash(Dir) + Rec.Name, Depth - 1);
        end
        else if CompareText(ExtractFileExt(Rec.Name), '.lnk') = 0 then
        begin
          Target := ShortcutTarget(AddBackslash(Dir) + Rec.Name);
          if IsPosExe(Target) then ZipCopyDir := ExtractFileDir(Target);
        end;
      end;
    until (ZipCopyDir <> '') or not FindNext(Rec);
  finally
    FindClose(Rec);
  end;
end;

{ True when setup, running with the rights it has, can write into Dir. }
function CanWriteTo(const Dir: String): Boolean;
var
  Probe: String;
begin
  Probe := AddBackslash(Dir) + '.orbixpos-setup-probe';
  Result := SaveStringToFile(Probe, 'probe', False);
  if Result then DeleteFile(Probe);
end;

{ Where a FIRST install goes. (An upgrade of an installed version never asks: Inno reuses the
  installed folder.) Over the zip copy when there is one we may write to, else the default. }
function DefaultDir(Param: String): String;
begin
  Result := ExpandConstant('{autopf}\OrbixPOS');
  ZipCopyDir := '';
  FindZipCopy(ExpandConstant('{userdesktop}'), 0);
  FindZipCopy(ExpandConstant('{commondesktop}'), 0);
  FindZipCopy(ExpandConstant('{userprograms}'), 1);
  FindZipCopy(ExpandConstant('{commonprograms}'), 1);
  if (ZipCopyDir = '') and IsPosExe(ExpandConstant('{sd}\OrbixPOS\pos_app.exe')) then
    ZipCopyDir := ExpandConstant('{sd}\OrbixPOS');
  if ZipCopyDir = '' then Exit;
  if CanWriteTo(ZipCopyDir) then
  begin
    Log('Found a copy installed from the zip at ' + ZipCopyDir + '; installing over it.');
    Result := ZipCopyDir;
  end
  else
  begin
    Log('Found a zip copy at ' + ZipCopyDir + ' but cannot write there; installing to ' + Result);
    ZipCopyDir := '';
  end;
end;

{ After installing: desktop shortcuts that start this pos_app.exe under another name (the
  "pos_app.exe - Shortcut" a zip install left behind) are removed, so the desktop has the one
  "OrbixPOS" shortcut. Only when that shortcut was chosen, so there is always a way to start. }
procedure RemoveOldDesktopShortcuts(const Dir: String);
var
  Rec: TFindRec;
  Exe: String;
begin
  Exe := ExpandConstant('{app}\pos_app.exe');
  if FindFirst(AddBackslash(Dir) + '*.lnk', Rec) then
  try
    repeat
      if (CompareText(Rec.Name, 'OrbixPOS.lnk') <> 0) and
         (CompareText(ShortcutTarget(AddBackslash(Dir) + Rec.Name), Exe) = 0) then
      begin
        if DeleteFile(AddBackslash(Dir) + Rec.Name) then
          Log('Removed old shortcut ' + AddBackslash(Dir) + Rec.Name);
      end;
    until not FindNext(Rec);
  finally
    FindClose(Rec);
  end;
end;

{ ---- Settings ---- }

{ The folder the till keeps its settings in, for the Windows user running setup. }
function SettingsDir(): String;
begin
  Result := ExpandConstant('{userappdata}\net.otapp\Orbix POS');
end;

function IsPosRunning(): Boolean;
var
  Locator, Service, Found: Variant;
begin
  Result := False;
  try
    Locator := CreateOleObject('WbemScripting.SWbemLocator');
    Service := Locator.ConnectServer('.', 'root\CIMV2');
    Found := Service.ExecQuery('SELECT ProcessId FROM Win32_Process WHERE Name = ''pos_app.exe''');
    Result := Found.Count > 0;
  except
    { Cannot ask Windows: carry on rather than block the install. }
    Log('Could not check for a running OrbixPOS: ' + GetExceptionMessage);
  end;
end;

{ Asks the person to close OrbixPOS until it is closed or they cancel. }
function WaitForPosClosed(const What: String): Boolean;
begin
  Result := True;
  while IsPosRunning() do
  begin
    if SuppressibleMsgBox('OrbixPOS is open on this PC.' + CRLF + CRLF +
        'Finish the sale in progress, close OrbixPOS, then click Retry to ' + What + '.' + CRLF +
        'An open shift is kept: the till resumes it when OrbixPOS starts again.',
        mbError, MB_RETRYCANCEL, IDCANCEL) = IDCANCEL then
    begin
      Result := False;
      Exit;
    end;
  end;
end;

function VcRuntimePresent(): Boolean;
var
  Installed: Cardinal;
begin
  Result :=
    (RegQueryDWordValue(HKLM64, VcRuntimeKey, 'Installed', Installed) and (Installed = 1)) or
    (RegQueryDWordValue(HKLM32, VcRuntimeKey, 'Installed', Installed) and (Installed = 1)) or
    (FileExists(ExpandConstant('{sys}\msvcp140.dll')) and
     FileExists(ExpandConstant('{sys}\vcruntime140.dll')) and
     FileExists(ExpandConstant('{sys}\vcruntime140_1.dll')));
end;

function InitializeSetup(): Boolean;
begin
  Result := True;
  if not VcRuntimePresent() then
    SuppressibleMsgBox('This PC does not have the Microsoft Visual C++ Redistributable (x64), ' +
      'which OrbixPOS needs.' + CRLF + CRLF +
      'Setup will continue, but OrbixPOS will not start until it is installed. Download it from:' +
      CRLF + VcRuntimeUrl, mbInformation, MB_OK, IDOK);
end;

{ Before the reset is accepted: an offline sale still waiting to be sent lives in that folder. }
function NextButtonClick(CurPageID: Integer): Boolean;
var
  Size: Integer;
begin
  Result := True;
  if (CurPageID = wpSelectTasks) and WizardIsTaskSelected('resetsettings') then
  begin
    if FileSize(SettingsDir() + '\offline\offline_queue.hive', Size) and (Size > 0) then
      Result := MsgBox('This till may still hold sales it made while the internet was down ' +
        'that have not reached the server yet.' + CRLF + CRLF +
        'Safer: click No, start OrbixPOS, sign in while the server can be reached, and let ' +
        'it send them. Then run setup again.' + CRLF + CRLF +
        'Reset anyway? (The old settings are kept in a renamed folder, not deleted.)',
        mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES;
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Result := '';
  if not WaitForPosClosed('continue the installation') then
    Result := 'OrbixPOS is still open. Close it and run setup again.';
end;

{ Renames the settings folder rather than deleting it: the old server address, printer set-up
  and any unsent offline sale can still be recovered from it. }
procedure ResetSettings();
var
  Dir, Kept: String;
begin
  Dir := SettingsDir();
  if not DirExists(Dir) then
  begin
    Log('Reset settings: nothing to reset at ' + Dir);
    Exit;
  end;
  Kept := Dir + ' (reset ' + GetDateTimeString('yyyy-mm-dd hhnnss', '-', #0) + ')';
  if RenameFile(Dir, Kept) then
    Log('Reset settings: ' + Dir + ' renamed to ' + Kept)
  else
    SuppressibleMsgBox('The till settings could not be reset (the folder is in use).' + CRLF +
      CRLF + 'OrbixPOS is installed and keeps its current settings. To reset them, close ' +
      'every OrbixPOS window and rename this folder by hand:' + CRLF + Dir,
      mbError, MB_OK, IDOK);
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if (CurStep = ssInstall) and WizardIsTaskSelected('resetsettings') then
    ResetSettings();
  if (CurStep = ssPostInstall) and WizardIsTaskSelected('desktopicon') then
  begin
    RemoveOldDesktopShortcuts(ExpandConstant('{userdesktop}'));
    RemoveOldDesktopShortcuts(ExpandConstant('{commondesktop}'));
  end;
end;

function InitializeUninstall(): Boolean;
begin
  Result := WaitForPosClosed('remove it');
end;
