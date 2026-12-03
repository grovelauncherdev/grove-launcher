param(
    [string]$Version = "0.1.0",
    [string]$Notes = "",
    [string]$GhPath = "gh",
    [switch]$Draft,
    [switch]$Prerelease
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path $root "build\release"
$setup = Join-Path $out "GroveSetup-$Version.exe"
$zip = Join-Path $out "Grove-win-x64.zip"

foreach ($file in @($setup, $zip)) {
    if (-not (Test-Path $file)) {
        throw "Missing $file. Run scripts\build-installer.ps1 first."
    }
}

if (-not $Notes) {
    $Notes = @"
Grove $Version

- Лаунчер Minecraft: Java Edition
- Аккаунты Microsoft, Ely.by и офлайн
- Сборки Fabric, Quilt, Forge и NeoForge
- Моды с Modrinth и логи запуска
- Восемь тем и свой акцент

Установщик скачает приложение и поставит его в %LOCALAPPDATA%\Programs\Grove.
"@
}

$tag = "v$Version"
& $GhPath release view $tag 2>$null | Out-Null
if ($LASTEXITCODE -eq 0) {
    Write-Host "Release $tag already exists, uploading assets ..."
    & $GhPath release upload $tag $setup $zip --clobber
} else {
    $arguments = @(
        "release", "create", $tag, $setup, $zip,
        "--title", "Grove $Version",
        "--notes", $Notes
    )
    if ($Draft) {
        $arguments += "--draft"
    }
    if ($Prerelease) {
        $arguments += "--prerelease"
    }
    & $GhPath @arguments
}

if ($LASTEXITCODE -ne 0) {
    throw "gh release failed."
}

Write-Host "Published $tag"
