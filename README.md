# Hermes Phone Client

Standalone Android phone client for Hermes.

## What It Contains

- Native Android app module: `app`
- Package: `local.hermes.mobile`
- Public/local Hermes connection support
- Phone install and public proxy scripts in `scripts`
- Optional Windows bridge assets in `server-bridge`

## Build

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

To compile default connection values into a local debug build:

```powershell
$env:HERMES_DEFAULT_URL='https://mobile.example.com'
$env:HERMES_DEFAULT_TOKEN='...'
.\gradlew.bat :app:assembleDebug --console=plain
```

Do not commit real tokens.

## Install To USB Phone

```powershell
.\scripts\install-usb.ps1
```

Runtime traffic goes through the URL configured inside the app. The client can fall back between a public Hermes URL and the local PC hotspot gateway when available.
