# Creates the HTTPS certificate for OrbixERP when you do NOT have a domain name.
#
#     powershell -ExecutionPolicy Bypass -File make-cert.ps1
#
# It builds a self-signed certificate covering localhost, this machine's LAN
# address and - on AWS EC2 - its public address, then writes certs\orbixerp.pfx
# and prints the lines to paste into .env.
#
# WHAT SELF-SIGNED MEANS, PLAINLY: traffic is encrypted, so passwords and
# invoices no longer cross the internet as readable text. But no public
# authority vouches for the certificate, so every browser shows a warning the
# first time and staff must click "Advanced -> Continue". The warning is also
# indistinguishable from a real interception attempt, which is why this is the
# fallback, not the goal.
#
# THE REASON IT IS A FALLBACK: Let's Encrypt and every other public authority
# refuse to issue for a bare IP address. A trusted, warning-free certificate
# requires a domain name - even a free one. If you get a domain later, point it
# at this machine and use win-acme (https://www.win-acme.com/) instead of this
# script; there is a note at the bottom of .env.
#
# Re-run this whenever the public IP changes. An EC2 public IP changes on every
# stop/start unless you attach an Elastic IP - do that, or the certificate stops
# matching the address people type.

param(
  [string[]] $Domain = @(),        # extra names, e.g. -Domain erp.mycompany.com
  [string[]] $ExtraIp = @(),       # extra addresses to cover
  [int]      $Years   = 3
)

$ErrorActionPreference = 'Stop'
$here     = Split-Path -Parent $MyInvocation.MyCommand.Path
$certDir  = Join-Path $here 'certs'
$pfxPath  = Join-Path $certDir 'orbixerp.pfx'

function Get-PrimaryIPv4 {
  $cfg = Get-NetIPConfiguration |
         Where-Object { $null -ne $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
         Select-Object -First 1
  if ($cfg) { return $cfg.IPv4Address.IPAddress }
  return $null
}

function Get-Ec2PublicIp {
  try {
    $t = Invoke-RestMethod -Method PUT -Uri 'http://169.254.169.254/latest/api/token' `
         -Headers @{'X-aws-ec2-metadata-token-ttl-seconds' = '60'} -TimeoutSec 2 -ErrorAction Stop
    return Invoke-RestMethod -Uri 'http://169.254.169.254/latest/meta-data/public-ipv4' `
           -Headers @{'X-aws-ec2-metadata-token' = $t} -TimeoutSec 2 -ErrorAction Stop
  } catch { return $null }
}

# --- collect the names and addresses the certificate must cover ---------------
$names = New-Object System.Collections.Generic.List[string]
$ips   = New-Object System.Collections.Generic.List[string]

$names.Add('localhost')
$ips.Add('127.0.0.1')

$lan = Get-PrimaryIPv4
if ($lan) { $ips.Add($lan); Write-Host "  LAN address:     $lan" }

$pub = Get-Ec2PublicIp
if ($pub) { $ips.Add($pub); Write-Host "  Public address:  $pub  (from EC2 metadata)" }

foreach ($d in $Domain)  { if ($d) { $names.Add($d);  Write-Host "  Domain:          $d" } }
foreach ($i in $ExtraIp) { if ($i) { $ips.Add($i);    Write-Host "  Extra address:   $i" } }

$names = $names | Select-Object -Unique
$ips   = $ips   | Select-Object -Unique

if (-not $pub -and $Domain.Count -eq 0 -and $ExtraIp.Count -eq 0) {
  Write-Host ""
  Write-Host "  NOTE  No public address was detected and none was given, so this"
  Write-Host "        certificate covers localhost and the LAN only. If people will"
  Write-Host "        reach this server over the internet, re-run as:"
  Write-Host "            .\make-cert.ps1 -ExtraIp <the public IP>"
}

# --- build the SAN extension --------------------------------------------------
# One 2.5.29.17 extension listing every name and address. A browser matches the
# address typed in the bar against THIS list - a certificate without the right
# entry produces a name-mismatch warning even though it is otherwise valid.
$sanParts = @()
foreach ($n in $names) { $sanParts += "DNS=$n" }
foreach ($i in $ips)   { $sanParts += "IPAddress=$i" }
$san = "2.5.29.17={text}" + ($sanParts -join '&')

if (-not (Test-Path $certDir)) { New-Item -ItemType Directory -Path $certDir | Out-Null }

# A random password: the file sits beside the .env that holds it, so the password
# guards nothing on its own - but a fixed, published one would be worse.
$bytes = New-Object byte[] 24
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$plainPw = [Convert]::ToBase64String($bytes) -replace '[^A-Za-z0-9]', ''
$securePw = ConvertTo-SecureString -String $plainPw -Force -AsPlainText

Write-Host ""
Write-Host "Creating the certificate..."

$cert = New-SelfSignedCertificate `
          -Subject "CN=OrbixERP" `
          -TextExtension @($san) `
          -KeyAlgorithm RSA -KeyLength 2048 `
          -NotAfter (Get-Date).AddYears($Years) `
          -CertStoreLocation "Cert:\CurrentUser\My" `
          -KeyExportPolicy Exportable

try {
  Export-PfxCertificate -Cert $cert -FilePath $pfxPath -Password $securePw | Out-Null
} finally {
  # Do not leave an exportable private key sitting in the personal store.
  Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)" -Force -ErrorAction SilentlyContinue
}

$lines = @(
  "# --- HTTPS (written by make-cert.ps1 on $(Get-Date -Format 'yyyy-MM-dd HH:mm')) ---",
  "ERP_API_PORT=443",
  "server.ssl.enabled=true",
  "server.ssl.key-store=file:./certs/orbixerp.pfx",
  "server.ssl.key-store-password=$plainPw",
  "server.ssl.key-store-type=PKCS12"
)
$envLinesPath = Join-Path $certDir 'env-lines.txt'
$lines | Set-Content -Path $envLinesPath -Encoding ASCII

Write-Host ""
Write-Host "  Created: $pfxPath"
Write-Host "  Covers:  $($sanParts -join ', ')"
Write-Host ""
Write-Host "  Now open .env and put these lines in, replacing the existing"
Write-Host "  ERP_API_PORT line. They are also saved in certs\env-lines.txt:"
Write-Host ""
foreach ($l in $lines) { Write-Host "      $l" }
Write-Host ""
Write-Host "  Then:  run\stop.cmd  and  run\start.cmd"
Write-Host "  Remember to open the new port: re-run run\install.cmd, and update"
Write-Host "  the AWS Security Group if this is an EC2 instance."
Write-Host ""
