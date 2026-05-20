# Architecture

## App

The phone app is a native Android application with a single app module:

```text
app/
```

Main package:

```text
local.hermes.mobile
```

Core responsibilities:

- Store Hermes URL, token, and model locally.
- Send chat requests to `/v1/chat/completions`.
- Load sessions through `/mobile/sessions`.
- Trigger remote control actions through `/mobile/control`.
- Poll sessions in the background and show notifications.
- Render a compact mobile command-center UI.

## Server Expectations

The configured Hermes endpoint should expose:

```text
/mobile/status
/mobile/sessions
/mobile/diagnostics
/mobile/control
/v1/chat/completions
```

## Connection Strategy

The app supports two roots:

- Public HTTPS root, configured by the user.
- Local PC hotspot root, currently `http://192.168.137.1:18764`.

Requests use the configured root first and retry the alternate root after network
errors. HTTP application errors are not silently retried as a different server.

## Secrets

No secrets should be stored in Git. Debug defaults can be injected at build time
through environment variables and are only intended for private local builds.
