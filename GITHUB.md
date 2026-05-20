# GitHub Setup

This repository is public. Do not publish secrets or machine-specific credentials.

## Repository

Recommended GitHub repository name:

```text
HermesPhoneClient
```

Recommended settings:

- Visibility: public
- Default branch: `main`
- Issues: enabled
- Wikis: disabled unless needed
- Projects: optional
- Dependabot alerts: enabled
- Secret scanning: enabled

## What Must Not Be Committed

- Hermes bearer tokens
- Cloudflare tunnel credentials
- Android signing keystores
- Release keystore passwords
- Local `.env` files

The app can read local debug defaults from environment variables:

```powershell
$env:HERMES_DEFAULT_URL='https://mobile.example.com'
$env:HERMES_DEFAULT_TOKEN='...'
.\gradlew.bat :app:assembleDebug --console=plain
```

These values are for local builds only and must not be committed.

## Build Check

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

## Release Build

```powershell
.\scripts\build-release.ps1
```

Release artifacts are written under `release/` and ignored by Git.

## Install

```powershell
.\scripts\install-usb.ps1
```

## Git Remote

After creating the private GitHub repository:

```powershell
git remote add origin https://github.com/<owner>/HermesPhoneClient.git
git push -u origin main
```
