# Reports where OrbixERP can be reached and, with -WaitForReady, waits until it
# actually answers before saying so.
#
# Called by run\install.cmd and run\start.cmd. Safe to run on its own:
#     powershell -ExecutionPolicy Bypass -File show-access.ps1
#
# It reads .env beside it, so the port and http/https shown are always the ones
# the service is really using.

param(
  [switch] $WaitForReady,
  [switch] $PortOnly   # print just the port, for run\install.cmd's firewall rule
)

$here    = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile = Join-Path $here '.env'

function Get-EnvValue([string]$key, [string]$fallback) {
  if (-not (Test-Path $envFile)) { return $fallback }
  $m = Select-String -Path $envFile -Pattern ("^\s*" + [regex]::Escape($key) + "\s*=\s*(.+?)\s*$") |
       Select-Object -First 1
  if ($m) { return $m.Matches[0].Groups[1].Value }
  return $fallback
}

$port   = [int](Get-EnvValue 'ERP_API_PORT' '8081')
$useTls = (Get-EnvValue 'server.ssl.enabled' 'false') -eq 'true'
$scheme = if ($useTls) { 'https' } else { 'http' }
# A port that is the scheme's default is left off the address people type.
$suffix = if (($useTls -and $port -eq 443) -or (-not $useTls -and $port -eq 80)) { '' } else { ":$port" }

if ($PortOnly) { Write-Output $port; exit 0 }

function Get-PrimaryIPv4 {
  # The adapter holding the default route - not merely the first IPv4 address,
  # which on a machine with Hyper-V or WSL is a virtual one nobody can reach.
  $cfg = Get-NetIPConfiguration |
         Where-Object { $null -ne $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
         Select-Object -First 1
  if ($cfg) { return $cfg.IPv4Address.IPAddress }
  return (Get-NetIPAddress -AddressFamily IPv4 |
          Where-Object { $_.IPAddress -ne '127.0.0.1' -and $_.IPAddress -notlike '169.254.*' } |
          Select-Object -First 1).IPAddress
}

function Get-Ec2Info {
  # IMDSv2 needs a token first; current instances reject the tokenless call.
  # Short timeouts so a non-AWS machine just moves on.
  try {
    $t = Invoke-RestMethod -Method PUT -Uri 'http://169.254.169.254/latest/api/token' `
         -Headers @{'X-aws-ec2-metadata-token-ttl-seconds' = '60'} -TimeoutSec 2 -ErrorAction Stop
    $h = @{'X-aws-ec2-metadata-token' = $t}
    $priv = Invoke-RestMethod -Uri 'http://169.254.169.254/latest/meta-data/local-ipv4' `
            -Headers $h -TimeoutSec 2 -ErrorAction Stop
    $pub = $null
    try {
      $pub = Invoke-RestMethod -Uri 'http://169.254.169.254/latest/meta-data/public-ipv4' `
             -Headers $h -TimeoutSec 2 -ErrorAction Stop
    } catch { }
    return [pscustomobject]@{ Private = $priv; Public = $pub }
  } catch { return $null }
}

function Test-Answering([string]$url) {
  # Windows PowerShell 5.1's Invoke-WebRequest cannot complete a TLS handshake
  # with this server even with certificate validation disabled - it fails with
  # "an unexpected error occurred on a send". Verified, so the probe uses
  # HttpClient, which works, and falls back to the curl.exe that ships in
  # System32 on Windows Server 2019 and later.
  try {
    Add-Type -AssemblyName System.Net.Http -ErrorAction Stop
    $h = New-Object System.Net.Http.HttpClientHandler
    $h.ServerCertificateCustomValidationCallback = `
      [System.Net.Http.HttpClientHandler]::DangerousAcceptAnyServerCertificateValidator
    $c = New-Object System.Net.Http.HttpClient($h)
    $c.Timeout = [TimeSpan]::FromSeconds(4)
    try { return ([int]$c.GetAsync($url).Result.StatusCode) -eq 200 }
    finally { $c.Dispose(); $h.Dispose() }
  } catch {
    $curl = Join-Path $env:SystemRoot 'System32\curl.exe'
    if (Test-Path $curl) {
      $code = & $curl -sk -o NUL -w "%{http_code}" --max-time 4 $url 2>$null
      return ($code -eq '200')
    }
    return $false
  }
}

if ($WaitForReady) {
  # Windows calls the service "started" the moment the process launches. The
  # application still has to run its database migrations, and if the database is
  # unreachable it exits a few seconds later - which would otherwise be reported
  # as a successful start. So wait for a real answer.
  Write-Host ""
  Write-Host "  Waiting for it to answer (first run migrates the database, which takes a minute)..."
  $ready = $false
  for ($i = 0; $i -lt 60; $i++) {
    if (Test-Answering "${scheme}://localhost:$port/api/v1/health") { $ready = $true; break }
    Start-Sleep -Seconds 2
  }
  if (-not $ready) {
    Write-Host ""
    Write-Host "  WARNING  The service is running but is not answering yet."
    Write-Host ""
    Write-Host "  The usual cause is the database. Check ERP_DB_URL, ERP_DB_USER and"
    Write-Host "  ERP_DB_PASSWORD in .env, and that PostgreSQL is running and reachable."
    Write-Host "  The reason will be named in  logs\orbixerp-service.out.log"
    Write-Host ""
    return
  }
  Write-Host "  It is answering."
}

$ip  = Get-PrimaryIPv4
$ec2 = Get-Ec2Info

Write-Host ""
Write-Host "  Reach it at:"
Write-Host "    On this machine   ${scheme}://localhost$suffix/"
if ($ec2) {
  Write-Host "    On the network    ${scheme}://$($ec2.Private)$suffix/    (inside the VPC)"
  if ($ec2.Public) {
    Write-Host "    From anywhere     ${scheme}://$($ec2.Public)$suffix/"
  }
} else {
  Write-Host "    On the network    ${scheme}://${ip}$suffix/"
}
Write-Host ""
Write-Host "  Staff install nothing - they just open that address."

if ($ec2) {
  Write-Host ""
  Write-Host "  AWS: there are TWO gates in front of that address and install.cmd"
  Write-Host "  only opens the first."
  Write-Host "    1. Windows Firewall  - done by run\install.cmd."
  Write-Host "    2. Security Group    - you add this in the AWS console. Until then"
  Write-Host "                           the page just hangs for everyone else:"
  Write-Host "                             Inbound, Custom TCP, port $port,"
  Write-Host "                             Source = who should reach it."
  if ($ec2.Public) {
    Write-Host ""
    Write-Host "  Also: an EC2 public IP changes every time the instance is stopped and"
    Write-Host "  started again, unless you attach an Elastic IP. Attach one, or the"
    Write-Host "  address staff bookmarked stops working."
  }
}

if (-not $useTls -and $ec2 -and $ec2.Public) {
  Write-Host ""
  Write-Host "  WARNING  This is reachable from the internet over plain HTTP. Passwords,"
  Write-Host "           invoices and customer records cross the internet as readable"
  Write-Host "           text that anyone on the path can capture."
  Write-Host "           Turn on HTTPS before staff use the public address:"
  Write-Host "               powershell -ExecutionPolicy Bypass -File make-cert.ps1"
  Write-Host "           and see the HTTPS section in .env."
}
Write-Host ""
