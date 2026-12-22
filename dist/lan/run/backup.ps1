<#
.SYNOPSIS
  Nightly database backup for the OrbixERP LAN / Windows-service package.

.DESCRIPTION
  Runs pg_dump (custom format, same as the Docker bundle and infra/prod) into a backups
  folder, prunes old dumps, logs to backups\backup.log and exits non-zero on any failure.
  Database settings come from resources\.env (ERP_DB_URL / ERP_DB_USER / ERP_DB_PASSWORD),
  the same file the service reads. A real Windows environment variable of the same name
  overrides the file, matching the service's own rule.

  Optional .env keys (all have defaults):
    ERP_BACKUP_DIR          where dumps go                      default <install>\backups
    ERP_BACKUP_RETAIN_DAYS  delete dumps older than this        default 14
    ERP_BACKUP_KEEP_MIN     never prune below this many dumps   default 3
    ERP_PG_DUMP_PATH        full path to pg_dump.exe            default: PATH, then Program Files

  The password is handed to pg_dump through PGPASSWORD for that child process only. It is
  never written to the log or the console.

.PARAMETER DryRun
  Print what would be done (resolved settings, pg_dump location, target file) and exit 0
  without running pg_dump or deleting anything. The password is never shown.
.PARAMETER EnvFile
  Override the .env location (testing).
.PARAMETER Quiet
  Used by the scheduled task. Output still goes to the log.
#>
[CmdletBinding()]
param(
  [switch]$DryRun,
  [switch]$Quiet,
  [string]$EnvFile
)

$ErrorActionPreference = 'Stop'
$here    = Split-Path -Parent $MyInvocation.MyCommand.Path
$install = Split-Path -Parent $here
if (-not $EnvFile) { $EnvFile = Join-Path $install 'resources\.env' }

$script:LogFile = $null
function Log([string]$msg, [string]$level = 'INFO') {
  $line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $level, $msg
  if ($script:LogFile) { try { Add-Content -Path $script:LogFile -Value $line -Encoding UTF8 } catch { } }
  if (-not $Quiet -or $level -ne 'INFO') { Write-Host $line }
}

# --- .env (Java .properties semantics, as the service reads it) ------------------------
function Read-Props([string]$path) {
  $h = @{}
  if (-not (Test-Path -LiteralPath $path)) { return $h }
  foreach ($raw in [System.IO.File]::ReadAllLines($path)) {
    $l = $raw.TrimStart()
    if ($l -eq '' -or $l.StartsWith('#') -or $l.StartsWith('!')) { continue }
    $m = [regex]::Match($l, '^([^=:\s]+)\s*[=:]\s*(.*?)\s*$')
    if (-not $m.Success) { continue }
    $v = $m.Groups[2].Value
    # Java escape handling: \\ -> \ , \: \= \# \! -> the character. (\uXXXX is not expected.)
    $v = [regex]::Replace($v, '\\(.)', '$1')
    $h[$m.Groups[1].Value] = $v
  }
  return $h
}
$props = Read-Props $EnvFile
function Cfg([string]$key, [string]$default) {
  $e = [Environment]::GetEnvironmentVariable($key)
  if ($e) { return $e }
  if ($props.ContainsKey($key) -and $props[$key] -ne '') { return $props[$key] }
  return $default
}
function CfgInt([string]$key, [int]$default) {
  $v = Cfg $key ''
  $n = 0
  if ([int]::TryParse($v, [ref]$n) -and $n -ge 0) { return $n }
  return $default
}

$backupDir = Cfg 'ERP_BACKUP_DIR' (Join-Path $install 'backups')
$retain    = CfgInt 'ERP_BACKUP_RETAIN_DAYS' 14
$keepMin   = CfgInt 'ERP_BACKUP_KEEP_MIN' 3

try {
  if (-not $DryRun) {
    if (-not (Test-Path -LiteralPath $backupDir)) { New-Item -ItemType Directory -Force -Path $backupDir | Out-Null }
    $script:LogFile = Join-Path $backupDir 'backup.log'
  }

  if (-not (Test-Path -LiteralPath $EnvFile) -and -not [Environment]::GetEnvironmentVariable('ERP_DB_URL')) {
    throw "Settings file not found: $EnvFile (and ERP_DB_URL is not set in the environment)."
  }

  # --- DB settings -----------------------------------------------------------------
  $url  = Cfg 'ERP_DB_URL' 'jdbc:postgresql://localhost:5432/erp'
  $user = Cfg 'ERP_DB_USER' 'erp'
  $pass = Cfg 'ERP_DB_PASSWORD' ''
  # jdbc:postgresql://host[:port]/db[?params]   (IPv6 hosts in [brackets] are accepted)
  $m = [regex]::Match($url, '^jdbc:postgresql://(\[[^\]]+\]|[^/:?]+)(?::(\d+))?/([^?;]+)')
  if (-not $m.Success) { throw "Cannot understand ERP_DB_URL (expected jdbc:postgresql://host:port/database)." }
  $dbHost = $m.Groups[1].Value.Trim('[', ']')
  $dbPort = if ($m.Groups[2].Success) { $m.Groups[2].Value } else { '5432' }
  $dbName = $m.Groups[3].Value
  if (-not $pass) { Log 'ERP_DB_PASSWORD is empty - relying on pgpass / trust authentication.' 'WARN' }

  # --- pg_dump ---------------------------------------------------------------------
  function Find-PgDump {
    $cfg = Cfg 'ERP_PG_DUMP_PATH' ''
    if ($cfg) {
      if (Test-Path -LiteralPath $cfg -PathType Leaf) { return $cfg }
      throw "ERP_PG_DUMP_PATH points at a file that does not exist: $cfg"
    }
    $c = Get-Command pg_dump.exe -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    # The scheduled task runs as SYSTEM, whose PATH is the machine PATH only.
    $roots = @($env:ProgramFiles, ${env:ProgramFiles(x86)}) | Where-Object { $_ }
    $hits = foreach ($r in $roots) {
      Get-ChildItem -Path (Join-Path $r 'PostgreSQL\*\bin\pg_dump.exe') -ErrorAction SilentlyContinue
    }
    # Highest major version wins: a newer pg_dump can dump an older server, not the reverse.
    $best = $hits | Sort-Object { [int](([regex]::Match($_.FullName, 'PostgreSQL\\(\d+)')).Groups[1].Value) } -Descending | Select-Object -First 1
    if ($best) { return $best.FullName }
    throw 'pg_dump.exe not found. Install the PostgreSQL client tools, or set ERP_PG_DUMP_PATH in resources\.env.'
  }

  $stamp   = Get-Date -Format 'yyyyMMdd_HHmmss'
  $final   = Join-Path $backupDir "orbixerp_$stamp.dump"
  $partial = "$final.partial"

  if ($DryRun) {
    $pgd = try { Find-PgDump } catch { "NOT FOUND ($($_.Exception.Message))" }
    Write-Host 'DRY RUN - nothing will be dumped or deleted.'
    Write-Host "  settings file : $EnvFile"
    Write-Host "  database      : $dbName @ ${dbHost}:$dbPort as $user (password: $(if ($pass) {'set'} else {'empty'}))"
    Write-Host "  pg_dump       : $pgd"
    Write-Host "  would write   : $final"
    Write-Host "  would prune   : orbixerp_*.dump older than $retain day(s) (always keeping the newest $keepMin)"
    Write-Host "  log file      : $(Join-Path $backupDir 'backup.log')"
    exit 0
  }

  $pgdump = Find-PgDump
  Log "Starting pg_dump of $dbName@${dbHost}:$dbPort -> $final"

  $prev = [Environment]::GetEnvironmentVariable('PGPASSWORD', 'Process')
  try {
    [Environment]::SetEnvironmentVariable('PGPASSWORD', $pass, 'Process')   # this process tree only
    $out = & $pgdump --host=$dbHost --port=$dbPort --username=$user --dbname=$dbName `
             --format=custom --compress=9 --no-password --file=$partial 2>&1
    $code = $LASTEXITCODE
  } finally {
    [Environment]::SetEnvironmentVariable('PGPASSWORD', $prev, 'Process')
  }
  if ($code -ne 0) {
    foreach ($o in $out) { Log ("pg_dump: " + $o) 'ERROR' }
    throw "pg_dump exited with code $code."
  }
  if (-not (Test-Path -LiteralPath $partial) -or (Get-Item -LiteralPath $partial).Length -le 0) {
    throw 'pg_dump reported success but produced no data.'
  }
  Move-Item -LiteralPath $partial -Destination $final -Force
  $mb = [math]::Round((Get-Item -LiteralPath $final).Length / 1MB, 1)
  Log "Dump complete: $final ($mb MB)"

  # Sanity check the archive is readable, when pg_restore sits beside pg_dump.
  $pgr = Join-Path (Split-Path -Parent $pgdump) 'pg_restore.exe'
  if (Test-Path -LiteralPath $pgr) {
    & $pgr --list $final *> $null
    if ($LASTEXITCODE -ne 0) { throw "The new dump failed a pg_restore --list check: $final" }
    Log 'Archive verified with pg_restore --list.'
  }

  # --- Retention -------------------------------------------------------------------
  if ($retain -gt 0) {
    $cut = (Get-Date).AddDays(-$retain)
    $all = @(Get-ChildItem -LiteralPath $backupDir -Filter 'orbixerp_*.dump' -File | Sort-Object LastWriteTime -Descending)
    $i = 0
    foreach ($f in $all) {
      $i++
      if ($i -le $keepMin) { continue }     # floor: a long outage must not prune everything
      if ($f.LastWriteTime -lt $cut) { Remove-Item -LiteralPath $f.FullName -Force; Log "Removed $($f.Name) (older than $retain days)" }
    }
  }
  # Stale partials from a crashed run
  Get-ChildItem -LiteralPath $backupDir -Filter '*.partial' -File -ErrorAction SilentlyContinue |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1) } | Remove-Item -Force -ErrorAction SilentlyContinue

  Log 'Backup finished OK.'
  exit 0
}
catch {
  if ($partial -and (Test-Path -LiteralPath $partial)) { Remove-Item -LiteralPath $partial -Force -ErrorAction SilentlyContinue }
  Log ("Backup FAILED: " + $_.Exception.Message) 'ERROR'
  exit 1
}
