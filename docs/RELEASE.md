# Release

## Debug APK

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

Output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Signed Release APK

```powershell
.\scripts\build-release.ps1
```

The release script creates or reuses a local signing key under:

```text
%LOCALAPPDATA%\HermesMobileClient\signing
```

Release artifacts are written to:

```text
release/
```

The release directory is ignored by Git.

## Versioning

Version fields live in:

```text
app/build.gradle.kts
```

Update both `versionCode` and `versionName` before a release.
