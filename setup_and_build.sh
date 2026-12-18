#!/usr/bin/env bash
set -euo pipefail

echo "=== SenseConnect One-Command Setup & Verification ==="

if [ -z "${JAVA_HOME:-}" ]; then
  if [ -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]; then
    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  fi
fi

if [ -f "app/google-services.json" ]; then
  echo "[OK] app/google-services.json found (Firebase plugin active)."
else
  echo "[INFO] app/google-services.json not present yet. Building in Firebase-ready mode."
fi

chmod +x ./gradlew
./gradlew testDebugUnitTest assembleDebug --no-daemon

echo "[OK] Build & unit tests passed: app/build/outputs/apk/debug/app-debug.apk"

if [ "${1:-}" = "--launch" ]; then
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  adb shell am start -n com.senseconnect.app/.ui.launch.LauncherActivity
fi
