<#
.SYNOPSIS
  Adds ERP_SECRETS_KEY to .env when it has none. An existing key is never replaced: a new one
  cannot open the email and SMS account passwords that the old one locked in the database.
#>
param([Parameter(Mandatory = $true)][string]$EnvFile)
$ErrorActionPreference = 'Stop'
try {
    $text = [System.IO.File]::ReadAllText($EnvFile)
    if ($text -match '(?m)^\s*ERP_SECRETS_KEY=[^\r\n]*\S') { exit 0 }

    $bytes = New-Object byte[] 32
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes)
    $random.Dispose()
    $key = ($bytes | ForEach-Object { $_.ToString('x2') }) -join ''

    # An empty line for it would win over, or be mistaken for, the real one.
    $text = $text -replace '(?m)^[ \t]*ERP_SECRETS_KEY=[ \t]*(\r?\n|\z)', ''
    $eol = if ($text.Contains("`r`n")) { "`r`n" } else { "`n" }
    if ($text.Length -gt 0 -and -not $text.EndsWith("`n")) { $text += $eol }
    $text += "ERP_SECRETS_KEY=$key$eol"
    [System.IO.File]::WriteAllText($EnvFile, $text, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host 'Added ERP_SECRETS_KEY to resources\.env. Keep a copy away from this machine and its backups.'
    exit 0
} catch {
    Write-Host "Could not add ERP_SECRETS_KEY: $($_.Exception.Message)"
    exit 1
}
