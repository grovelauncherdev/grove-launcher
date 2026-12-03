param(
    [string]$Version = "0.1.0",
    [string]$JcefDir = "",
    [switch]$SkipBuild,
    [switch]$SkipTests,
    [string]$OutDir = "",
    [string]$PayloadUrl = "",
    [string]$SourceDir = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    if (-not $SkipBuild) {
        & (Join-Path $PSScriptRoot "package-windows.ps1") `
            -Version $Version -JcefDir $JcefDir -SkipTests:$SkipTests
        if ($LASTEXITCODE -ne 0) {
            throw "package-windows.ps1 failed."
        }
    }

    if (-not $SourceDir) {
        $SourceDir = Join-Path $root "dist-app\Grove"
    }
    $SourceDir = [System.IO.Path]::GetFullPath($SourceDir)
    if (-not (Test-Path (Join-Path $SourceDir "Grove.exe"))) {
        throw "Grove.exe was not found in $SourceDir. Build the app image first."
    }

    if (-not $OutDir) {
        $OutDir = Join-Path $root "build\release"
    }
    New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

    $zip = Join-Path $OutDir "Grove-win-x64.zip"
    if (Test-Path $zip) {
        Remove-Item $zip -Force
    }

    Write-Host "Packing payload from $SourceDir ..."
    $tar = Join-Path $env:SystemRoot "System32\tar.exe"
    if (-not (Test-Path $tar)) {
        throw "tar.exe was not found. Windows 10 1803 or newer is required."
    }
    & $tar -a -c -f $zip -C $SourceDir .
    if ($LASTEXITCODE -ne 0) {
        throw "Could not create $zip."
    }

    $hash = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant()
    $size = (Get-Item $zip).Length

    if (-not $PayloadUrl) {
        $PayloadUrl = "https://github.com/grovelauncherdev/grove-launcher/releases/download/v$Version/Grove-win-x64.zip"
    }

    $asm = "0.0.0.0"
    if ($Version -match '^\d+\.\d+\.\d+(\.\d+)?$') {
        $parts = @($Version.Split('.'))
        while ($parts.Count -lt 4) {
            $parts += "0"
        }
        $asm = ($parts[0..3] -join '.')
    }

    $setupDir = Join-Path $root "build\setup"
    New-Item -ItemType Directory -Force -Path $setupDir | Out-Null
    $buildInfo = Join-Path $setupDir "BuildInfo.g.cs"

    $info = @"
using System.Reflection;

[assembly: AssemblyTitle("Grove Setup")]
[assembly: AssemblyProduct("Grove")]
[assembly: AssemblyCompany("Grove")]
[assembly: AssemblyDescription("Grove launcher installer")]
[assembly: AssemblyVersion("$asm")]
[assembly: AssemblyFileVersion("$asm")]
[assembly: AssemblyInformationalVersion("$Version")]

namespace GroveSetup
{
    internal static class BuildInfo
    {
        public const string Version = "$Version";
        public const string PayloadUrl = "$PayloadUrl";
        public const string PayloadSha256 = "$hash";
        public const long PayloadSize = $size;
    }
}
"@
    Set-Content -Path $buildInfo -Value $info -Encoding UTF8

    $fw = Join-Path $env:SystemRoot "Microsoft.NET\Framework64\v4.0.30319"
    if (-not (Test-Path (Join-Path $fw "csc.exe"))) {
        $fw = Join-Path $env:SystemRoot "Microsoft.NET\Framework\v4.0.30319"
    }
    $csc = Join-Path $fw "csc.exe"
    if (-not (Test-Path $csc)) {
        throw "csc.exe was not found. .NET Framework 4.8 is required."
    }

    $source = Join-Path $root "packaging\windows\setup\GroveSetup.cs"
    $manifest = Join-Path $root "packaging\windows\setup\app.manifest"
    $icon = Join-Path $root "packaging\windows\grove.ico"
    $exe = Join-Path $OutDir "GroveSetup-$Version.exe"

    $references = @(
        "System.dll",
        "System.Core.dll",
        "System.Drawing.dll",
        "System.Windows.Forms.dll",
        "System.IO.Compression.dll",
        "System.IO.Compression.FileSystem.dll",
        "System.Net.Http.dll",
        "Microsoft.CSharp.dll"
    )

    $compile = @(
        "/nologo",
        "/target:winexe",
        "/platform:anycpu",
        "/optimize+",
        "/codepage:65001",
        "/out:$exe",
        "/win32icon:$icon",
        "/win32manifest:$manifest"
    )
    foreach ($reference in $references) {
        $path = Join-Path $fw $reference
        if (Test-Path $path) {
            $compile += "/r:$path"
        }
    }
    $compile += $source
    $compile += $buildInfo

    Write-Host "Compiling installer ..."
    & $csc @compile
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $exe)) {
        throw "csc failed."
    }

    $offline = Join-Path $OutDir "GroveSetup-$Version-offline.exe"
    $footer = New-Object byte[] 48
    [BitConverter]::GetBytes([int64]$size).CopyTo($footer, 0)
    $hashBytes = New-Object byte[] 32
    for ($index = 0; $index -lt 32; $index++) {
        $hashBytes[$index] = [Convert]::ToByte($hash.Substring($index * 2, 2), 16)
    }
    $hashBytes.CopyTo($footer, 8)
    [System.Text.Encoding]::ASCII.GetBytes("GRVPAY01").CopyTo($footer, 40)

    if (Test-Path $offline) {
        Remove-Item $offline -Force
    }
    $output = [System.IO.File]::Create($offline)
    try {
        foreach ($part in @($exe, $zip)) {
            $input = [System.IO.File]::OpenRead($part)
            try {
                $input.CopyTo($output)
            } finally {
                $input.Dispose()
            }
        }
        $output.Write($footer, 0, $footer.Length)
    } finally {
        $output.Dispose()
    }

    Write-Host ""
    Write-Host ("Payload: {0} ({1:N1} MB)" -f $zip, ($size / 1MB))
    Write-Host ("SHA-256: {0}" -f $hash)
    Write-Host ("Setup:   {0} ({1:N0} KB)" -f $exe, ((Get-Item $exe).Length / 1KB))
    Write-Host ("Offline: {0} ({1:N1} MB)" -f $offline, ((Get-Item $offline).Length / 1MB))
} finally {
    Pop-Location
}
