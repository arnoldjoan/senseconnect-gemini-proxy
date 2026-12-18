@echo off
setlocal enabledelayedexpansion
echo === SenseConnect One-Command Setup ^& Verification ===

if not defined JAVA_HOME (
    if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" (
        set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
        echo [OK] Using Android Studio JBR: !JAVA_HOME!
    ) else (
        echo [ERROR] JAVA_HOME is not set and Android Studio JBR was not found.
        exit /b 1
    )
) else (
    echo [OK] Using JAVA_HOME: !JAVA_HOME!
)

if exist "app\google-services.json" (
    echo [OK] app\google-services.json found ^(Firebase plugin active^).
) else (
    echo [INFO] app\google-services.json not present yet. Building in Firebase-ready mode.
)

call gradlew.bat testDebugUnitTest assembleDebug --no-daemon
if errorlevel 1 (
    echo [ERROR] Build or unit tests failed.
    exit /b %errorlevel%
)

echo [OK] Build ^& unit tests passed: app\build\outputs\apk\debug\app-debug.apk

if /I "%1"=="--launch" (
    where adb >nul 2>nul
    if errorlevel 1 (
        if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" (
            "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
            "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" shell am start -n com.senseconnect.app/.ui.launch.LauncherActivity
        ) else (
            echo [WARN] adb not found; open Android Studio to deploy APK.
        )
    ) else (
        adb install -r app\build\outputs\apk\debug\app-debug.apk
        adb shell am start -n com.senseconnect.app/.ui.launch.LauncherActivity
    )
)

echo === Completed Successfully ===
endlocal
