param(
    [string]$PackageName = "local.hermes.mobile"
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$InstallPublic = Join-Path $Root "scripts\install-public.ps1"

if (-not (Test-Path -LiteralPath $InstallPublic)) {
    throw "install-public.ps1 not found at $InstallPublic"
}

Write-Host "USB is used only for ADB install. Hermes traffic uses the public HTTPS tunnel."
& $InstallPublic -PackageName $PackageName
