param(
    [string]$PackageName = "local.hermes.mobile"
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Gradlew = Join-Path $Root "gradlew.bat"
$ReleaseDir = Join-Path $Root "release"
$SigningDir = Join-Path $env:LOCALAPPDATA "HermesMobileClient\signing"
$Keystore = Join-Path $SigningDir "hermes-mobile-release.jks"
$PasswordFile = Join-Path $SigningDir "release-password.txt"
$Alias = "hermes-mobile"
$JavaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "C:\Program Files\Android\Android Studio\jbr" }
$AndroidHome = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$Keytool = Join-Path $JavaHome "bin\keytool.exe"
$BuildTools = Get-ChildItem -LiteralPath (Join-Path $AndroidHome "build-tools") -Directory |
    Sort-Object Name -Descending |
    Select-Object -First 1

if (-not $BuildTools) {
    throw "Android build-tools not found under $AndroidHome\build-tools"
}

$Zipalign = Join-Path $BuildTools.FullName "zipalign.exe"
$Apksigner = Join-Path $BuildTools.FullName "apksigner.bat"
if (-not (Test-Path -LiteralPath $Keytool)) { throw "keytool not found: $Keytool" }
if (-not (Test-Path -LiteralPath $Zipalign)) { throw "zipalign not found: $Zipalign" }
if (-not (Test-Path -LiteralPath $Apksigner)) { throw "apksigner not found: $Apksigner" }

New-Item -ItemType Directory -Force -Path $SigningDir, $ReleaseDir | Out-Null

if ((-not (Test-Path -LiteralPath $PasswordFile)) -or ((Get-Item -LiteralPath $PasswordFile).Length -eq 0)) {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    [Convert]::ToBase64String($bytes).TrimEnd("=") | Set-Content -LiteralPath $PasswordFile -NoNewline
}

$Password = Get-Content -LiteralPath $PasswordFile -Raw

if (-not (Test-Path -LiteralPath $Keystore)) {
    & $Keytool `
        -genkeypair `
        -v `
        -keystore $Keystore `
        -storepass $Password `
        -keypass $Password `
        -alias $Alias `
        -keyalg RSA `
        -keysize 4096 `
        -validity 10000 `
        -dname "CN=Hermes Mobile, OU=Hermes, O=Hermes, L=Local, S=Local, C=US"
}

Push-Location $Root
try {
    & $Gradlew clean assembleRelease
} finally {
    Pop-Location
}

$UnsignedApk = Join-Path $Root "app\build\outputs\apk\release\app-release-unsigned.apk"
if (-not (Test-Path -LiteralPath $UnsignedApk)) {
    throw "Unsigned release APK not found: $UnsignedApk"
}

$VersionText = Select-String -Path (Join-Path $Root "app\build.gradle.kts") -Pattern 'versionName = "([^"]+)"' |
    Select-Object -First 1 |
    ForEach-Object { $_.Matches[0].Groups[1].Value }

if (-not $VersionText) {
    $VersionText = "unknown"
}

$AlignedApk = Join-Path $ReleaseDir "HermesMobile-$VersionText-universal-aligned.apk"
$SignedApk = Join-Path $ReleaseDir "HermesMobile-$VersionText-universal.apk"
$ShaFile = "$SignedApk.sha256"
$InstallFile = Join-Path $ReleaseDir "INSTALL.md"
$SignedApkName = Split-Path -Leaf $SignedApk

& $Zipalign -p -f 4 $UnsignedApk $AlignedApk
& $Apksigner sign `
    --ks $Keystore `
    --ks-key-alias $Alias `
    --ks-pass "pass:$Password" `
    --key-pass "pass:$Password" `
    --out $SignedApk `
    $AlignedApk
& $Apksigner verify --verbose --print-certs $SignedApk | Out-Host

$Hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $SignedApk).Hash.ToLowerInvariant()
"$Hash  $SignedApkName" | Set-Content -LiteralPath $ShaFile

@"
# Hermes Mobile $VersionText

This is a universal signed release APK for $PackageName.

## Install

1. Copy $SignedApkName to the Android phone.
2. Open the APK on the phone and allow installation from this source if Android asks.
3. Open Hermes Mobile.
4. Go to Settings / Настройки.
5. Enter the user's public Hermes URL and access token.
6. Tap Check / Проверить.

## Hermes Server Requirements

The URL must expose a Hermes Mobile compatible HTTPS endpoint:

- `/mobile/status`
- `/mobile/sessions`
- `/v1/chat/completions`

This repository can expose that API with:

``````powershell
.\scripts\start-public-web.ps1
``````

## Checksum

``````text
$Hash  $SignedApkName
``````

## Signing Key

Future updates for the same installed app must be signed with the same release key used for this build.
"@ | Set-Content -LiteralPath $InstallFile -Encoding UTF8

Write-Host "Release APK:"
Write-Host $SignedApk
Write-Host "SHA256:"
Write-Host $Hash
