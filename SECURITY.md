# Security

## Private Repository Policy

This repository is private because it contains client code and operational scripts for a personal Hermes setup.

## Secrets

Never commit:

- Hermes bearer tokens.
- Cloudflare tunnel credentials.
- Android signing keys.
- Release keystore passwords.
- Local `.env` files.

Use environment variables for local debug defaults:

```powershell
$env:HERMES_DEFAULT_URL='https://mobile.example.com'
$env:HERMES_DEFAULT_TOKEN='...'
```

## Reporting

Open a private GitHub issue for security concerns and avoid pasting live tokens into issue text.
