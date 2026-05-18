param(
    [int]$HermesPort = 8642,
    [int]$ProxyPort = 18764,
    [string]$Hostname = "",
    [string]$TunnelName = "hermes-mobile",
    [string]$TunnelId = ""
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Runtime = Join-Path $env:LOCALAPPDATA "HermesMobileBridge"
$ProxyScript = Join-Path $Root "hermes-public-proxy.mjs"
$ProxyLog = Join-Path $Runtime "proxy.log"
$TunnelLog = Join-Path $Runtime "cloudflared.out.log"
$TunnelErrLog = Join-Path $Runtime "cloudflared.err.log"
$StateFile = Join-Path $Runtime "state.json"
$TokenFile = Join-Path $Runtime "token.txt"
$TunnelConfigFile = Join-Path $Runtime "cloudflared-hermes-mobile.yml"

New-Item -ItemType Directory -Force -Path $Runtime | Out-Null

try {
    Invoke-RestMethod "http://127.0.0.1:$HermesPort/health" -TimeoutSec 5 | Out-Null
} catch {
    throw "Hermes API is not responding on http://127.0.0.1:$HermesPort/health. Start Hermes Gateway/Desktop first or pass -HermesPort."
}

$Node = (Get-Command node -ErrorAction SilentlyContinue).Source
if (-not $Node) {
    throw "Node.js is required. Install it from https://nodejs.org/ and run this script again."
}

$Cloudflared = (Get-Command cloudflared -ErrorAction SilentlyContinue).Source
if (-not $Cloudflared) {
    winget install --id Cloudflare.cloudflared --exact --accept-package-agreements --accept-source-agreements --silent | Out-Host
    $Cloudflared = (Get-Command cloudflared -ErrorAction SilentlyContinue).Source
}
if (-not $Cloudflared) {
    throw "cloudflared was not found. Install Cloudflare cloudflared and run again."
}

$Token = if (Test-Path -LiteralPath $TokenFile) {
    (Get-Content -LiteralPath $TokenFile -Raw).Trim()
} else {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}
Set-Content -LiteralPath $TokenFile -Value $Token -Encoding ASCII

Get-CimInstance Win32_Process |
    Where-Object { $_.CommandLine -like "*hermes-public-proxy.mjs*" -or $_.CommandLine -like "*cloudflared*tunnel*" -and $_.CommandLine -like "*$ProxyPort*" -or $_.CommandLine -like "*cloudflared-hermes-mobile.yml*" } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }

Remove-Item -LiteralPath $ProxyLog, $TunnelLog, $TunnelErrLog -Force -ErrorAction SilentlyContinue

$proxyArgs = @("/c", "set HERMES_PUBLIC_PROXY_PORT=$ProxyPort&& set HERMES_ORIGIN=http://127.0.0.1:$HermesPort&& set HERMES_PUBLIC_TOKEN=$Token&& `"$Node`" `"$ProxyScript`" 1> `"$ProxyLog`" 2>&1")
Start-Process -FilePath "cmd.exe" -ArgumentList $proxyArgs -WindowStyle Hidden | Out-Null

Start-Sleep -Seconds 2
Invoke-RestMethod "http://127.0.0.1:$ProxyPort/proxy-health" -TimeoutSec 5 | Out-Null

if ($Hostname -and $TunnelId) {
    $CredentialFile = Join-Path $env:USERPROFILE ".cloudflared\$TunnelId.json"
    if (-not (Test-Path -LiteralPath $CredentialFile)) {
        throw "Named tunnel credentials were not found: $CredentialFile. Run: cloudflared tunnel login; cloudflared tunnel create $TunnelName"
    }

@"
tunnel: $TunnelId
credentials-file: $CredentialFile
protocol: http2
edge-ip-version: "4"

ingress:
  - hostname: $Hostname
    service: http://127.0.0.1:$ProxyPort
  - service: http_status:404
"@ | Set-Content -LiteralPath $TunnelConfigFile -Encoding ASCII

    Start-Process -FilePath $Cloudflared -ArgumentList @("tunnel", "--config", $TunnelConfigFile, "--no-autoupdate", "run", $TunnelName) -RedirectStandardOutput $TunnelLog -RedirectStandardError $TunnelErrLog -WindowStyle Hidden | Out-Null
    $PublicUrl = "https://$Hostname"
} else {
    Start-Process -FilePath $Cloudflared -ArgumentList @("tunnel", "--url", "http://127.0.0.1:$ProxyPort", "--no-autoupdate") -RedirectStandardOutput $TunnelLog -RedirectStandardError $TunnelErrLog -WindowStyle Hidden | Out-Null
    $PublicUrl = ""
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 1
        $text = (Get-Content -LiteralPath $TunnelLog -Raw -ErrorAction SilentlyContinue) + "`n" + (Get-Content -LiteralPath $TunnelErrLog -Raw -ErrorAction SilentlyContinue)
        $match = [regex]::Match($text, "https://[-a-zA-Z0-9.]+\.trycloudflare\.com")
        if ($match.Success) {
            $PublicUrl = $match.Value
            break
        }
    }
    if (-not $PublicUrl) {
        throw "Cloudflare quick tunnel did not print a public URL. Check $TunnelLog and $TunnelErrLog"
    }
}

$state = [ordered]@{
    publicUrl = $PublicUrl
    token = $Token
    proxyUrl = "http://127.0.0.1:$ProxyPort"
    hermesOrigin = "http://127.0.0.1:$HermesPort"
    tunnelName = if ($Hostname -and $TunnelId) { $TunnelName } else { "quick-tunnel" }
    hostname = $Hostname
    startedAt = (Get-Date).ToString("o")
}
$state | ConvertTo-Json | Set-Content -LiteralPath $StateFile -Encoding UTF8

Write-Host ""
Write-Host "Hermes Mobile URL:"
Write-Host $PublicUrl
Write-Host ""
Write-Host "Hermes Mobile token:"
Write-Host $Token
Write-Host ""
Write-Host "Enter these values in the Android app Settings, then tap Check."
Write-Host "State file: $StateFile"
