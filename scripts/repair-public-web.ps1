param(
    [string]$PublicUrl = "https://hermes.thegreathermes.us",
    [int]$TimeoutSec = 20
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$StartScript = Join-Path $Root "scripts\start-public-web.ps1"

function Test-PublicWeb {
    try {
        $response = Invoke-WebRequest -Uri "$PublicUrl/?health=$(Get-Random)" -UseBasicParsing -TimeoutSec $TimeoutSec
        return ($response.StatusCode -eq 200 -and $response.Content -match "Great Hermes")
    } catch {
        return $false
    }
}

if (Test-PublicWeb) {
    [pscustomobject]@{
        status = "ok"
        action = "none"
        publicUrl = $PublicUrl
    }
    exit 0
}

& $StartScript | Out-Host
Start-Sleep -Seconds 3

if (-not (Test-PublicWeb)) {
    throw "Public Hermes site is still unavailable after restart: $PublicUrl"
}

[pscustomobject]@{
    status = "repaired"
    action = "start-public-web"
    publicUrl = $PublicUrl
}
