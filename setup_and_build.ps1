<#
.SYNOPSIS
    SenseConnect One-Command Build, Test, and Optional Install Script (Windows PowerShell).
.USAGE
    .\setup_and_build.ps1
    .\setup_and_build.ps1 -InstallAndLaunch
#>
param(
    [switch]$InstallAndLaunch
)

$ErrorActionPreference = "Stop"

Write-Host "=== SenseConnect One-Command Setup & Verification ===" -ForegroundColor Cyan

# 1. Detect JDK (prefer JAVA_HOME, fallback to Android Studio bundled JBR)
if (-not $env:JAVA_HOME -or -not (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
    $studioJbr = "C:\Program Files\Android\Android Studio\jbr"
    if (Test-Path "$studioJbr\bin\java.exe") {
        $env:JAVA_HOME = $studioJbr
        Write-Host "[OK] Using Android Studio JBR at $env:JAVA_HOME" -ForegroundColor Green
    } else {
        Write-Error "JDK not found. Set JAVA_HOME to JDK 17/21 or install Android Studio."
        exit 1
    }
} else {
    Write-Host "[OK] Using JAVA_HOME=$env:JAVA_HOME" -ForegroundColor Green
}

# 2. Check Firebase google-services.json status (informational, does not block build)
if (Test-Path "app\google-services.json") {
    Write-Host "[OK] app\google-services.json found (Firebase plugin active)." -ForegroundColor Green
} else {
    Write-Host "[INFO] app\google-services.json not present yet. App will build in Firebase-ready mode." -ForegroundColor Yellow
}

# 3. Run JVM unit tests and build Debug APK
Write-Host "[STEP] Running unit tests and assembling Debug APK..." -ForegroundColor Cyan
& .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
if ($LASTEXITCODE -ne 0) {
    Write-Error "Gradle build/test failed with exit code $LASTEXITCODE"
    exit $LASTEXITCODE
}

$apkPath = "app\build\outputs\apk\debug\app-debug.apk"
if (Test-Path $apkPath) {
    Write-Host "[OK] Debug APK built: $apkPath" -ForegroundColor Green
}

# 4. Optional install & launch on connected device/emulator
if ($InstallAndLaunch) {
    $adb = Get-Command adb -ErrorAction SilentlyContinue
    if (-not $adb) {
        $sdkAdb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
        if (Test-Path $sdkAdb) { $adb = $sdkAdb }
    }
    if ($adb) {
        Write-Host "[STEP] Installing APK via ADB..." -ForegroundColor Cyan
        & $adb install -r $apkPath
        & $adb shell am start -n com.senseconnect.app/.ui.launch.LauncherActivity
        Write-Host "[OK] Launched SenseConnect on device." -ForegroundColor Green
    } else {
        Write-Host "[WARN] adb not found on PATH; open Android Studio to deploy $apkPath." -ForegroundColor Yellow
    }
}

Write-Host "=== Completed Successfully ===" -ForegroundColor Green
