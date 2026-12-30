<#
.SYNOPSIS
    Packages Loopy Shoe Store POS into a native Windows desktop application using JDK 21 jpackage.

.DESCRIPTION
    Builds (unless -SkipBuild is passed) the shaded Fat JAR at target\loopy-shoe-pos.jar
    and invokes JDK 21 jpackage to generate either:
      - app-image (default): Portable folder target\dist\LoopyShoePOS\LoopyShoePOS.exe with bundled JRE (no WiX required)
      - exe / msi          : Native Windows installer (requires WiX Toolset v3+ on PATH)

.EXAMPLE
    .\scripts\build-exe.ps1
    .\scripts\build-exe.ps1 -SkipBuild
    .\scripts\build-exe.ps1 -Type exe
#>
[CmdletBinding()]
param(
    [ValidateSet("app-image", "exe", "msi")]
    [string]$Type = "app-image",

    [switch]$SkipBuild,

    [string]$AppVersion = "2.0.0"
)

$ErrorActionPreference = "Stop"

$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$TargetDir   = Join-Path $ProjectRoot "target"
$FatJar      = Join-Path $TargetDir "loopy-shoe-pos.jar"
$StagingDir  = Join-Path $TargetDir "jpackage-input"
$DistDir     = Join-Path $TargetDir "dist"

Write-Host "==> Project root: $ProjectRoot" -ForegroundColor Cyan

# 1. Locate jpackage from PATH or JAVA_HOME
$jpackageCmd = Get-Command jpackage -ErrorAction SilentlyContinue
if (-not $jpackageCmd -and $env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME "bin\jpackage.exe"
    if (Test-Path $candidate) {
        $jpackageCmd = Get-Item $candidate
    }
}
if (-not $jpackageCmd) {
    throw "JDK 21 'jpackage' was not found. Ensure JDK 21 bin directory is on PATH or set JAVA_HOME."
}
$jpackageExe = $jpackageCmd.Source
if (-not $jpackageExe) { $jpackageExe = $jpackageCmd.FullName }
Write-Host "==> Using jpackage: $jpackageExe" -ForegroundColor Cyan

# 2. Build Fat JAR if requested or missing
if (-not $SkipBuild -or -not (Test-Path $FatJar)) {
    Write-Host "==> Building shaded Fat JAR via Maven Wrapper..." -ForegroundColor Cyan
    Push-Location $ProjectRoot
    try {
        & .\mvnw.cmd -B -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            throw "Maven package failed with exit code $LASTEXITCODE"
        }
    } finally {
        Pop-Location
    }
}

if (-not (Test-Path $FatJar)) {
    throw "Expected Fat JAR not found at $FatJar"
}

# 3. Prepare clean staging input & destination directories
if (Test-Path $StagingDir) { Remove-Item $StagingDir -Recurse -Force }
if (Test-Path $DistDir)    { Remove-Item $DistDir -Recurse -Force }
New-Item -ItemType Directory -Path $StagingDir -Force | Out-Null
New-Item -ItemType Directory -Path $DistDir -Force | Out-Null

Copy-Item $FatJar -Destination (Join-Path $StagingDir "loopy-shoe-pos.jar")

# 4. Run jpackage
$jpackageArgs = @(
    "--type", $Type,
    "--input", $StagingDir,
    "--dest", $DistDir,
    "--name", "LoopyShoePOS",
    "--app-version", $AppVersion,
    "--vendor", "Loopy Shoe Store",
    "--description", "Desktop POS and Shoe Inventory Management System",
    "--main-jar", "loopy-shoe-pos.jar",
    "--main-class", "com.loopy.shoestore.Main",
    "--java-options", "-Dfile.encoding=UTF-8",
    "--java-options", "-Xms128m",
    "--java-options", "-Xmx512m"
)

if ($Type -eq "exe" -or $Type -eq "msi") {
    $jpackageArgs += @("--win-shortcut", "--win-menu", "--win-dir-chooser")
}

Write-Host "==> Running jpackage (--type $Type)..." -ForegroundColor Cyan
& $jpackageExe @jpackageArgs
if ($LASTEXITCODE -ne 0) {
    throw "jpackage failed with exit code $LASTEXITCODE"
}

# 5. Copy .env.example next to portable app-image for convenience
if ($Type -eq "app-image") {
    $appOutDir = Join-Path $DistDir "LoopyShoePOS"
    $envExample = Join-Path $ProjectRoot ".env.example"
    if (Test-Path $envExample) {
        Copy-Item $envExample -Destination (Join-Path $appOutDir ".env.example")
    }
    Write-Host ""
    Write-Host "SUCCESS! Portable Windows app generated at:" -ForegroundColor Green
    Write-Host "  $appOutDir\LoopyShoePOS.exe" -ForegroundColor White
    Write-Host "Tip: Start MySQL via 'docker compose up -d' and place your '.env' beside LoopyShoePOS.exe (or set DB_* env vars)." -ForegroundColor Yellow
} else {
    Write-Host ""
    Write-Host "SUCCESS! Windows installer generated inside:" -ForegroundColor Green
    Write-Host "  $DistDir" -ForegroundColor White
}
