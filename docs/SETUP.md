# Setup

## Requirements

- Windows 10/11.
- Android Studio or Android SDK.
- Java 21.
- Android phone with USB debugging enabled.
- Running Hermes Mobile/Public endpoint.

## Build

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

## Install

```powershell
.\scripts\install-usb.ps1
```

USB is only needed for installation and debugging. Runtime traffic uses the URL
configured inside the app.

## Connection Modes

### Public URL

Use a public HTTPS URL when the phone is outside the local network.

Example:

```text
https://mobile.example.com
```

### Local PC Hotspot Gateway

Use the local gateway when the phone is connected to the PC-hosted hotspot.

Default fallback:

```text
http://192.168.137.1:18764
```

The app can automatically retry the local gateway after a public URL connection
failure and retry the public URL after a local gateway failure.

## Debug Defaults

For private local debug builds only:

```powershell
$env:HERMES_DEFAULT_URL='https://mobile.example.com'
$env:HERMES_DEFAULT_TOKEN='...'
.\gradlew.bat :app:assembleDebug --console=plain
```

Do not commit real token values.
