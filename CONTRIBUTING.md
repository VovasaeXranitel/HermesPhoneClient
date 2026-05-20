# Contributing

This is a private project. Keep changes small, reviewable, and focused.

## Local Checks

Run before pushing:

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

## Rules

- Do not commit secrets, tokens, tunnel credentials, or signing keys.
- Keep runtime configuration in Android settings, environment variables, or local ignored files.
- Prefer focused commits with clear messages.
- Update docs when changing install, release, or connection behavior.
- Keep phone-specific code in this repository. Wear OS code lives in `HermesWatchClient`.

## Pull Requests

Use the PR template and include:

- What changed.
- Why it changed.
- How it was tested.
- Any user-visible behavior changes.
