param(
    [string]$Version = "0.3.0",
    [string]$JcefDir = "",
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    if (-not $env:JAVA_HOME) {
        throw "Set JAVA_HOME to a JDK 21 before packaging."
    }
    $jpackage = Join-Path $env:JAVA_HOME "bin\jpackage.exe"
    if (-not (Test-Path $jpackage)) {
        throw "jpackage was not found in JAVA_HOME."
    }

    $gradlew = Join-Path $root "gradlew.bat"
    if ($SkipTests) {
        & $gradlew installDist --no-daemon --console=plain
    } else {
        & $gradlew test installDist --no-daemon --console=plain
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed."
    }

    if (Test-Path "dist-app") {
        Remove-Item "dist-app" -Recurse -Force
    }

    & $jpackage `
        --type app-image `
        --name Grove `
        --app-version $Version `
        --vendor "Grove" `
        --description "Grove, Minecraft launcher" `
        --input "build\install\grove-launcher\lib" `
        --main-jar "grove-launcher-$Version.jar" `
        --main-class "gg.grove.launcher.Bootstrap" `
        --icon "packaging\windows\grove.ico" `
        --java-options "-Dfile.encoding=UTF-8" `
        --dest "dist-app"
    if ($LASTEXITCODE -ne 0) {
        throw "jpackage failed."
    }

    $candidates = @()
    if ($JcefDir) { $candidates += $JcefDir }
    if ($env:GROVE_HOME) { $candidates += (Join-Path $env:GROVE_HOME "cache\jcef") }
    if ($env:APPDATA) { $candidates += (Join-Path $env:APPDATA "Grove\cache\jcef") }

    $source = $candidates |
        Where-Object { $_ -and (Test-Path (Join-Path $_ "build_meta.json")) } |
        Select-Object -First 1

    if ($source) {
        Copy-Item $source "dist-app\Grove\app\jcef" -Recurse -Force
        Write-Host "Bundled JCEF from $source"
    } else {
        Write-Warning "JCEF was not bundled. The first start will download it into GROVE_HOME\cache\jcef."
    }

    $exe = Join-Path $root "dist-app\Grove\Grove.exe"
    if (-not (Test-Path $exe)) {
        throw "Grove.exe was not created."
    }
    $size = (Get-ChildItem (Join-Path $root "dist-app\Grove") -Recurse -File |
        Measure-Object Length -Sum).Sum / 1MB
    Write-Host ("Ready: {0} ({1:N1} MB)" -f $exe, $size)
} finally {
    Pop-Location
}
