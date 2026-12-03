param(
    [string]$Version = "0.2.0",
    [string]$NotesFile = "",
    [string]$GhPath = "gh",
    [string]$GitPath = "",
    [switch]$Draft,
    [switch]$Prerelease
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

if ($GitPath) {
    $env:Path = (Split-Path -Parent $GitPath) + ";" + $env:Path
}

$out = Join-Path $root "build\release"
$setup = Join-Path $out "GroveSetup-$Version.exe"
$zip = Join-Path $out "Grove-win-x64.zip"
$offline = Join-Path $out "GroveSetup-$Version-offline.exe"

foreach ($file in @($setup, $zip)) {
    if (-not (Test-Path $file)) {
        throw "Missing $file. Run scripts\build-installer.ps1 first."
    }
}

$assets = @($setup, $zip)
if (Test-Path $offline) {
    $assets += $offline
}

if (-not $NotesFile) {
    $NotesFile = Join-Path $root "packaging\release-notes.md"
}
if (-not (Test-Path $NotesFile)) {
    throw "Release notes not found: $NotesFile"
}

$tag = "v$Version"
$exists = $false
try {
    & $GhPath release view $tag --json tagName 2>&1 | Out-Null
    $exists = ($LASTEXITCODE -eq 0)
} catch {
    $exists = $false
}

if ($exists) {
    Write-Host "Release $tag already exists, uploading assets ..."
    & $GhPath release upload $tag @assets --clobber
    & $GhPath release edit $tag --notes-file $NotesFile
} else {
    $arguments = @("release", "create", $tag) + $assets + @(
        "--title", "Grove $Version",
        "--notes-file", $NotesFile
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
