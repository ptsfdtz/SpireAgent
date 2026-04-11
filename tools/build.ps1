param(
    [switch]$SkipClean
)

$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$distRoot = Join-Path $repoRoot ".gradle-dist"
$gradleVersion = "6.9.4"
$gradleHome = Join-Path $distRoot "gradle-$gradleVersion"
$gradleBat = Join-Path $gradleHome "bin\gradle.bat"
$zipPath = Join-Path $distRoot "gradle-$gradleVersion-bin.zip"
$zipUrl = "https://services.gradle.org/distributions/gradle-$gradleVersion-bin.zip"

if (-not (Test-Path $gradleBat)) {
    New-Item -ItemType Directory -Force -Path $distRoot | Out-Null
    Write-Host "Downloading Gradle $gradleVersion ..."
    Invoke-WebRequest -Uri $zipUrl -OutFile $zipPath
    Write-Host "Extracting Gradle ..."
    Expand-Archive -Path $zipPath -DestinationPath $distRoot -Force
}

Push-Location $repoRoot
try {
    if ($SkipClean) {
        & $gradleBat jar
    } else {
        & $gradleBat clean jar
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE."
    }
} finally {
    Pop-Location
}

Write-Host "Build complete."
Write-Host "Artifact: $repoRoot\build\libs\SpireAgent-0.1.0.jar"
