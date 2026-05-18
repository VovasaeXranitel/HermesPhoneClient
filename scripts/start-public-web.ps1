param(
    [int]$HermesPort = 8642,
    [int]$ProxyPort = 18764,
    [string]$TunnelName = "hermes-mobile",
    [string]$TunnelId = "540f5897-a288-473f-9d6b-0ceb29b33b30",
    [string]$PublicHostname = "hermes.thegreathermes.us",
    [string]$SecondaryHostname = "mobile.thegreathermes.us",
    [string]$WslDistro = "Ubuntu-22.04"
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Runtime = Join-Path $env:LOCALAPPDATA "HermesStack\mobile-public-web"
$ProxyLog = Join-Path $Runtime "proxy.log"
$TunnelLog = Join-Path $Runtime "cloudflared.out.log"
$TunnelErrLog = Join-Path $Runtime "cloudflared.err.log"
$StateFile = Join-Path $Runtime "state.json"
$TokenFile = Join-Path $Runtime "token.txt"
$TunnelConfigFile = Join-Path $Runtime "cloudflared-hermes-mobile.yml"
$ProxyScript = Join-Path $Root "scripts\hermes-public-proxy.mjs"

New-Item -ItemType Directory -Force -Path $Runtime | Out-Null

function Test-HermesApi {
    try {
        Invoke-RestMethod "http://127.0.0.1:$HermesPort/health" -TimeoutSec 5 | Out-Null
        return $true
    } catch {
        return $false
    }
}

function Stop-HermesGatewayProcesses {
    Get-CimInstance Win32_Process |
        Where-Object {
            $_.Name -eq "wsl.exe" -and
            $_.CommandLine -like "*hermes gateway run*"
        } |
        ForEach-Object {
            Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
        }
}

function Start-HermesGateway {
    Stop-HermesGatewayProcesses

    $GatewayOutLog = Join-Path $Runtime "hermes-gateway-wsl.out.log"
    $GatewayErrLog = Join-Path $Runtime "hermes-gateway-wsl.err.log"
    Remove-Item -LiteralPath $GatewayOutLog, $GatewayErrLog -Force -ErrorAction SilentlyContinue

    # Keep wsl.exe itself alive. Detached Linux background jobs are unreliable
    # after Windows reboot/interop startup and can disappear when wsl.exe exits.
    $GatewayCommand = "cd `$HOME/.hermes/hermes-agent && exec ./venv/bin/python ./hermes gateway run --replace --accept-hooks"
    $GatewayArgs = "-d $WslDistro -- bash -lc '$GatewayCommand'"
    Start-Process `
        -FilePath "wsl.exe" `
        -ArgumentList $GatewayArgs `
        -WindowStyle Hidden `
        -RedirectStandardOutput $GatewayOutLog `
        -RedirectStandardError $GatewayErrLog `
        -PassThru | Out-Null
}

if (-not (Test-HermesApi)) {
    Start-HermesGateway
    for ($i = 0; $i -lt 20; $i++) {
        Start-Sleep -Seconds 1
        if (Test-HermesApi) { break }
    }
}

if (-not (Test-HermesApi)) {
    throw "Hermes API is not responding on http://127.0.0.1:$HermesPort/health after gateway start attempt"
}

$Cloudflared = (Get-Command cloudflared -ErrorAction SilentlyContinue).Source
if (-not $Cloudflared) {
    $DefaultCloudflared = Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages\Cloudflare.cloudflared_Microsoft.Winget.Source_8wekyb3d8bbwe\cloudflared.exe"
    if (Test-Path -LiteralPath $DefaultCloudflared) {
        $Cloudflared = $DefaultCloudflared
    }
}
if (-not $Cloudflared) {
    $ProgramFilesCloudflared = "C:\Program Files (x86)\cloudflared\cloudflared.exe"
    if (Test-Path -LiteralPath $ProgramFilesCloudflared) {
        $Cloudflared = $ProgramFilesCloudflared
    }
}
if (-not $Cloudflared) {
    winget install --id Cloudflare.cloudflared --exact --accept-package-agreements --accept-source-agreements --silent | Out-Host
    $Cloudflared = (Get-Command cloudflared -ErrorAction SilentlyContinue).Source
}
if (-not $Cloudflared) {
    $ProgramFilesCloudflared = "C:\Program Files (x86)\cloudflared\cloudflared.exe"
    if (Test-Path -LiteralPath $ProgramFilesCloudflared) {
        $Cloudflared = $ProgramFilesCloudflared
    }
}
if (-not $Cloudflared) {
    throw "cloudflared was not found after install"
}

$Node = (Get-Command node -ErrorAction Stop).Source
$Token = if (Test-Path -LiteralPath $TokenFile) {
    (Get-Content -LiteralPath $TokenFile -Raw).Trim()
} else {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}
Set-Content -LiteralPath $TokenFile -Value $Token -Encoding ASCII

Get-CimInstance Win32_Process |
    Where-Object {
        ($_.Name -eq "node.exe" -and $_.CommandLine -like "*hermes-public-proxy.mjs*") -or
        ($_.Name -eq "cloudflared.exe" -and ($_.CommandLine -like "*cloudflared*tunnel*127.0.0.1:$ProxyPort*" -or $_.CommandLine -like "*cloudflared*tunnel*run*$TunnelName*" -or $_.CommandLine -like "*cloudflared-hermes-mobile.yml*"))
    } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }

Remove-Item -LiteralPath $ProxyLog, $TunnelLog, $TunnelErrLog -Force -ErrorAction SilentlyContinue

$env:HERMES_PUBLIC_PROXY_PORT = "$ProxyPort"
$env:HERMES_PUBLIC_PROXY_BIND = "0.0.0.0"
$env:HERMES_ORIGIN = "http://127.0.0.1:$HermesPort"
$env:HERMES_PUBLIC_TOKEN = $Token
Start-Process -FilePath $Node -ArgumentList @($ProxyScript) | Out-Null

Start-Sleep -Seconds 2
try {
    Invoke-RestMethod "http://127.0.0.1:$ProxyPort/proxy-health" -TimeoutSec 5 | Out-Null
} catch {
    throw "Public proxy did not start. Check $ProxyLog"
}

$CredentialFile = Join-Path $env:USERPROFILE ".cloudflared\$TunnelId.json"
if (-not (Test-Path -LiteralPath $CredentialFile)) {
    throw "Named Cloudflare tunnel credentials were not found: $CredentialFile. Run cloudflared tunnel login/create first."
}

@"
tunnel: $TunnelId
credentials-file: $CredentialFile

ingress:
  - hostname: $PublicHostname
    service: http://127.0.0.1:$ProxyPort
  - hostname: $SecondaryHostname
    service: http://127.0.0.1:$ProxyPort
  - service: http_status:404
"@ | Set-Content -LiteralPath $TunnelConfigFile -Encoding ASCII

$tunnelArgs = @("tunnel", "--config", $TunnelConfigFile, "--protocol", "http2", "--no-autoupdate", "run", $TunnelName)
Start-Process -FilePath $Cloudflared -ArgumentList $tunnelArgs | Out-Null

$PublicUrl = "https://$PublicHostname"
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 1
    try {
        Invoke-RestMethod "$PublicUrl/proxy-health" -Headers @{ Authorization = "Bearer $Token" } -TimeoutSec 5 | Out-Null
        break
    } catch {
        if ($i -eq 59) {
            throw "Named Cloudflare tunnel did not become reachable at $PublicUrl. Check $TunnelErrLog"
        }
    }
}

$state = [ordered]@{
    publicUrl = $PublicUrl
    token = $Token
    proxyUrl = "http://127.0.0.1:$ProxyPort"
    hermesOrigin = "http://127.0.0.1:$HermesPort"
    tunnelName = $TunnelName
    tunnelId = $TunnelId
    hostname = $PublicHostname
    secondaryHostname = $SecondaryHostname
    edgeBindAddress = $null
    tunnelConfig = $TunnelConfigFile
    startedAt = (Get-Date).ToString("o")
}

$state | ConvertTo-Json | Set-Content -LiteralPath $StateFile -Encoding UTF8

Write-Host "Hermes public web URL: $PublicUrl"
Write-Host "Bearer token: saved to $TokenFile"
Write-Host "State: $StateFile"
