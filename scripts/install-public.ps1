param(
    [string]$PackageName = "local.hermes.mobile"
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$StateFile = Join-Path $env:LOCALAPPDATA "HermesStack\mobile-public-web\state.json"
$Sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$Adb = Join-Path $Sdk "platform-tools\adb.exe"
$Gradlew = Join-Path $Root "gradlew.bat"
$Apk = Join-Path $Root "app\build\outputs\apk\debug\app-debug.apk"
$JavaHome = "C:\Program Files\Android\Android Studio\jbr"

& (Join-Path $Root "scripts\start-public-web.ps1") | Out-Host

if (-not (Test-Path -LiteralPath $StateFile)) {
    throw "Public web state file not found: $StateFile"
}

$state = Get-Content -LiteralPath $StateFile -Raw | ConvertFrom-Json

try {
    Invoke-RestMethod "$($state.publicUrl)/health" -Headers @{ Authorization = "Bearer $($state.token)" } -TimeoutSec 15 | Out-Null
} catch {
    throw "Public Hermes URL is not reachable with token: $($state.publicUrl)"
}

$devicesText = & $Adb devices
$deviceLines = $devicesText | Where-Object { $_ -match "^\S+\s+(device|unauthorized|offline)$" }
if (-not $deviceLines) {
    throw "No Android phone is visible through ADB. Enable USB debugging and reconnect the cable."
}

$bad = $deviceLines | Where-Object { $_ -match "\s+(unauthorized|offline)$" }
if ($bad) {
    throw "Phone is visible but not authorized. Unlock it and accept the USB debugging RSA prompt:`n$($bad -join "`n")"
}

$env:JAVA_HOME = $JavaHome
$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
$env:Path = "$JavaHome\bin;$Sdk\platform-tools;$Sdk\cmdline-tools\latest\bin;$env:Path"

Push-Location $Root
try {
    & $Gradlew assembleDebug
} finally {
    Pop-Location
}

& $Adb install -r $Apk | Out-Host
& $Adb shell monkey -p $PackageName -c android.intent.category.LAUNCHER 1 | Out-Host

Write-Host "Installed universal Hermes Mobile."
Write-Host "Use this public URL in the app settings:"
Write-Host $state.publicUrl
Write-Host "Use this access token in the app settings:"
Write-Host $state.token
