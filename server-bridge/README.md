# Hermes Mobile Server Bridge

This folder is for the Windows PC where Hermes is installed.

It exposes a token-protected public HTTPS URL for Hermes Mobile.

## Requirements

- Windows PC with Hermes Desktop/Gateway already running.
- Node.js for Windows.
- `winget` available, or `cloudflared` already installed.
- Cloudflare quick tunnel works without a domain. A named tunnel/custom hostname is optional.

## Quick Start

Open PowerShell in this folder and run:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\Start-HermesMobileBridge.ps1
```

The script prints:

```text
Hermes Mobile URL:
https://....trycloudflare.com

Hermes Mobile token:
...
```

Open Hermes Mobile on Android:

1. Go to `Настройки`.
2. Paste the URL.
3. Paste the token.
4. Tap `Проверить`.

## Named Domain

If the user owns a domain in Cloudflare and has created a named tunnel:

```powershell
cloudflared tunnel login
cloudflared tunnel create hermes-mobile
cloudflared tunnel route dns hermes-mobile mobile.example.com
.\Start-HermesMobileBridge.ps1 -Hostname mobile.example.com -TunnelName hermes-mobile -TunnelId <tunnel-uuid>
```

## Autostart

After the bridge works manually:

```powershell
.\Register-HermesMobileBridgeStartup.ps1
```

## Notes

- The public URL points to this bridge, not directly to Hermes.
- Requests without the token are rejected.
- Quick tunnel URLs change when the tunnel restarts.
- A named tunnel/custom hostname is recommended for daily use.
