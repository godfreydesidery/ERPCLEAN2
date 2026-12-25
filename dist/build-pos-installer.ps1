<#
    Builds the OrbixPOS Windows installer from a release zip. MAINTAINER TOOL - never shipped.

      .\dist\build-pos-installer.ps1                         # from the newest general zip of pubspec's version
      .\dist\build-pos-installer.ps1 -Zip dist\orbixpos\2026-12-25_1840_1.15.0+38\OrbixPOS-1.15.0+38-windows.zip
      .\dist\build-pos-installer.ps1 -Force                  # replace an existing setup.exe

    The setup.exe is written NEXT TO the zip it was built from (same dated folder). Without -Zip
    it takes the newest dist\orbixpos\*\OrbixPOS-<pubspec version>-windows.zip (general build, no
    tag; folders sort by their date prefix), else the legacy dist\ root path. When it is run
    directly, BUILD.txt in that folder is not touched (build-pos.ps1 writes it).

    dist\build-pos.ps1 runs this at the end of every release build, so normally you never call
    it yourself. Call it directly to make the installer for a zip that was built before the
    installer existed: it does not rebuild anything.

    It unzips the release zip, checks pos_app.exe carries the zip's version, and compiles
    pos_app\windows\installer\orbixpos.iss over those exact files into
    OrbixPOS-<version>-setup.exe beside the zip. The installer and the zip of one version therefore hold
    the same app, byte for byte. It prints the SHA-256.

    What the installer does (install, upgrade in place, settings reset, uninstall) is described
    at the top of orbixpos.iss and in pos_app\release\README.md.

    The setup.exe is not code-signed: Windows SmartScreen shows "Windows protected your PC" on
    first run (More info > Run anyway), exactly as it does for pos_app.exe from the zip.

    Requirements: Inno Setup 6 (winget install JRSoftware.InnoSetup).
#>

[CmdletBinding()]
param(
    # The release zip. Default: the newest dist\orbixpos\<stamp>_<ver>\OrbixPOS-<pubspec version>-windows.zip
    # (legacy fallback: dist\OrbixPOS-<pubspec version>-windows.zip).
    [string] $Zip,
    # Overwrite OrbixPOS-<version>-setup.exe next to the zip if it already exists.
    [switch] $Force
)

$ErrorActionPreference = 'Stop'

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot  = Split-Path -Parent $ScriptDir
$PosDir    = Join-Path $RepoRoot 'pos_app'
$Iss       = Join-Path $PosDir 'windows\installer\orbixpos.iss'
$Icon      = Join-Path $PosDir 'windows\runner\resources\app_icon.ico'

function Write-Step { param([string]$m) Write-Host ''; Write-Host "==> $m" -ForegroundColor White }
function Write-Ok   { param([string]$m) Write-Host "  ok  $m" -ForegroundColor Green }
function Stop-WithError {
    param([string]$m)
    Write-Host ''; Write-Host 'ERROR' -ForegroundColor Red; Write-Host ''; Write-Host $m; Write-Host ''
    exit 1
}

# ---------------------------------------------------------------------------
Write-Step 'Checking tools'
$Iscc = (Get-Command ISCC.exe -ErrorAction SilentlyContinue).Source
if (-not $Iscc) {
    $Iscc = @(
        (Join-Path $env:LOCALAPPDATA 'Programs\Inno Setup 6\ISCC.exe'),
        (Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6\ISCC.exe'),
        (Join-Path $env:ProgramFiles 'Inno Setup 6\ISCC.exe')
    ) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
}
if (-not $Iscc) {
    Stop-WithError ("Inno Setup 6 is not installed.`n`n" +
        "Install it once with:  winget install JRSoftware.InnoSetup")
}
foreach ($f in $Iss, $Icon) { if (-not (Test-Path $f)) { Stop-WithError "Not found: $f" } }
Write-Ok "Inno Setup: $Iscc"

if (-not $Zip) {
    $line = Select-String -Path (Join-Path $PosDir 'pubspec.yaml') -Pattern '^version:\s*(\S+)' | Select-Object -First 1
    if ($null -eq $line) { Stop-WithError "No 'version:' line in pos_app\pubspec.yaml." }
    $ver = $line.Matches[0].Groups[1].Value
    $zipName = "OrbixPOS-$ver-windows.zip"
    # Newest dated build folder (names start with yyyy-MM-dd_HHmm, so name order = time order)
    # holding the general (untagged) zip of this version; else the legacy dist-root path.
    $found = $null
    $posRoot = Join-Path $ScriptDir 'orbixpos'
    if (Test-Path $posRoot) {
        $found = Get-ChildItem $posRoot -Directory | Sort-Object Name -Descending |
            ForEach-Object { Join-Path $_.FullName $zipName } |
            Where-Object { Test-Path $_ } | Select-Object -First 1
    }
    if ($found) { $Zip = $found } else { $Zip = Join-Path $ScriptDir $zipName }
}
if (-not (Test-Path $Zip)) { Stop-WithError "Release zip not found: $Zip`n`nBuild it first with dist\build-pos.ps1." }
$Zip = (Resolve-Path $Zip).Path

$ZipName = Split-Path -Leaf $Zip
if ($ZipName -notmatch '^OrbixPOS-((\d+)\.(\d+)\.(\d+)\+(\d+))(-[a-z0-9]+)?-windows\.zip$') {
    Stop-WithError "$ZipName is not a release zip name (OrbixPOS-<x.y.z+n>[-<tag>]-windows.zip)."
}
$Version  = $Matches[1]
$Numeric  = "$($Matches[2]).$($Matches[3]).$($Matches[4]).$($Matches[5])"
$BuildName = "$($Matches[2]).$($Matches[3]).$($Matches[4])"
$Suffix   = "$($Matches[6])"            # '' for the general build, '-kilimanjaro' for a client build
$SetupPath = Join-Path (Split-Path -Parent $Zip) "OrbixPOS-$Version$Suffix-setup.exe"   # next to the zip
Write-Ok "zip $ZipName (version $Version)"

if ((Test-Path $SetupPath) -and -not $Force) {
    Stop-WithError ("$SetupPath already exists.`n`nPass -Force to replace it.")
}

# ---------------------------------------------------------------------------
Write-Step 'Unpacking the release'
$Staging = Join-Path ([IO.Path]::GetTempPath()) "orbixpos-setup-$Version-$(Get-Date -Format 'yyyyMMddHHmmss')"
try {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::ExtractToDirectory($Zip, $Staging)

    $Exe = Join-Path $Staging 'pos_app.exe'
    if (-not (Test-Path $Exe)) { Stop-WithError "$ZipName has no pos_app.exe at its top level." }
    $ExeVersion = (Get-Item $Exe).VersionInfo.ProductVersion
    if ($ExeVersion -and -not $ExeVersion.StartsWith($BuildName)) {
        Stop-WithError "pos_app.exe in $ZipName is stamped '$ExeVersion', not $Version."
    }
    foreach ($f in 'data', 'README.txt', 'Docs\OrbixPOS-User-Manual.docx') {
        if (-not (Test-Path (Join-Path $Staging $f))) { Stop-WithError "$ZipName is missing $f." }
    }
    Write-Ok "pos_app.exe $ExeVersion, data\, README.txt and Docs\ present"

    # -----------------------------------------------------------------------
    Write-Step 'Compiling the installer'
    if (Test-Path $SetupPath) { Remove-Item -Force $SetupPath }
    # Compile into a folder of its own, then name the file: Inno always writes
    # OrbixPOS-<version>-setup.exe, which must never overwrite the general build when this is a
    # client build of the same version.
    $InnoOut = "$Staging-out"
    New-Item -ItemType Directory -Force -Path $InnoOut | Out-Null
    & $Iscc /Qp "/DAppVersion=$Version" "/DAppVersionNumeric=$Numeric" "/DSourceDir=$Staging" `
        "/DOutputDir=$InnoOut" "/DIconFile=$Icon" $Iss
    if ($LASTEXITCODE -ne 0) { Stop-WithError "Inno Setup failed (exit code $LASTEXITCODE). See the output above." }
    $Built = Join-Path $InnoOut "OrbixPOS-$Version-setup.exe"
    if (-not (Test-Path $Built)) { Stop-WithError "Inno Setup produced no $Built." }
    Move-Item -Force $Built $SetupPath
} finally {
    Remove-Item -Recurse -Force $Staging, "$Staging-out" -ErrorAction SilentlyContinue
}

$Item = Get-Item $SetupPath
$Sha = (Get-FileHash -Algorithm SHA256 $SetupPath).Hash.ToLower()
Write-Ok ("{0} ({1:N1} MB)" -f $Item.Name, ($Item.Length / 1MB))
Write-Ok "SHA-256 $Sha"

Write-Host ''
Write-Host "Done. Installer: $SetupPath" -ForegroundColor Green
Write-Host 'Before handing it over: run it on a test PC, start OrbixPOS, do a test sale and print.'
