# SenseConnect — Phase 4 & Phase 5 Engineering Report

**Project:** `SenseConnect` (`com.senseconnect.app`)  
**Stack:** Java 11, Android XML Layouts, Material 3, Gradle 9.4.1, AGP 9.2.1, `minSdk 26`, `compileSdk 36.1`, `targetSdk 36`  
**Build Date:** 2026-12-19

---

## 1. Completed Features (Implemented & Build/Unit-Test Verified)

### Preserved Features (Phases 1–3)
- Firebase Authentication (`LauncherActivity`, `LoginActivity`, `RegisterActivity`, `ForgotPasswordActivity`, `AccountActivity`) with Android Keystore AES-256-GCM session storage (`SecurePreferences`).
- Room persistence (`SenseConnectDatabase`) upgraded non-destructively from v1 → v2 → v3 (`MIGRATION_1_2`, `MIGRATION_2_3`) with exported schemas (`1.json`, `2.json`, `3.json`).
- Multi-step `DisabilityOnboardingActivity` (8 disability options, multi-select, privacy consent, editable defaults, review step, TTS read-step).
- `AccessibilityProfileManager` + `PersonalizedDashboardAdapter` + `MainActivity` dynamic dashboard + `AccessibilitySettingsActivity`.
- `VisionActivity` full-resolution `FileProvider` OCR + ML Kit + `TtsManager` + offline scan saving + new RBAC camera guard & temporary file cleanup on destroy.

### New Features Implemented (Phases 4 & 5)
1. **R1 — Obstacle Detection & Navigation (`ObstacleNavigationActivity`, `ObstacleGuidanceEngine`, `ObstacleReading`, `PendantBleScanner`)**
   - Real-time proximity classification (`DANGER <=60 cm`, `WARNING <=120 cm`, `CAUTION <=200 cm`, `CLEAR >200 cm`), directional evasion advice (`Left`, `Ahead`, `Right`), voice + haptic alerts, and anti-spam throttling.
   - Real Android compass orientation via `SensorManager` (`TYPE_ROTATION_VECTOR`).
   - Real BLE pendant scanner (`PendantBleScanner`) requesting Bluetooth permissions strictly just-in-time, plus ASCII ESP32 telemetry packet parser (`DIST:xx,DIR:L|C|R`).
   - Ephemeral on-device camera brightness & edge-contrast scene check (RBAC-protected, never saved/uploaded).
   - Clearly badged **Testable Simulation Mode** (`SIMULATED SENSOR INPUT`) so distance, direction, voice, and haptic alerts can be tested honestly without physical ESP32 hardware.

2. **R2 — Communication Conversion (`CommunicationActivity`, `CommunicationHelper`, `SignCard`)**
   - **Speech-to-Text (STT):** Live captions using Android `SpeechRecognizer` with partial results, RBAC + just-in-time `RECORD_AUDIO` permission, and language tags (`te-IN`, `hi-IN`, `en-US`, etc.).
   - **Text-to-Speech (TTS):** Large text input, quick phrases, Stop control, and Full-Screen Visual Card display.
   - **Sign & Visual Cards:** 6 structured visual sign/gesture cards with icons, gesture cues, full-screen readable display, and one-tap speech output, plus an in-session Conversation Log.

3. **R3 — Emergency Help / SOS (`SosActivity`, `SosWorkflowHelper`, `EmergencyContactEntity`, `EmergencyContactDao`, `SosRepository`)**
   - Room-persisted emergency contacts (add, set primary, delete, validation).
   - Explicit opt-in GPS location toggle using `LocationManager` (just-in-time location permission only when toggled/triggered).
   - Accessible 5-second cancellable countdown with haptic pulses and spoken countdown.
   - Pre-filled SMS (`ACTION_SENDTO` `smsto:`) and Dialer (`ACTION_DIAL` `tel:`) dispatch with clipboard fallback and explicit user disclosure regarding final carrier confirmation.

4. **R4 — Role-Based Access Control & Privacy Protection (`UserRole`, `AccessControlManager`, `PermissionGuard`)**
   - `PRIMARY_USER` (full assistive capabilities) vs `CAREGIVER` (read/support access; blocked from Camera OCR, Camera Obstacle, Microphone STT, GPS Location, SOS Trigger, and Profile/Contact mutations).
   - Role persisted in Room (`user_profiles.role`) and Keystore-encrypted `SecurePreferences`, switchable in `AccountActivity`.
   - Just-in-time permissions across all modules; temporary OCR photos purged in `VisionActivity.onDestroy()`; encrypted prefs excluded in `backup_rules.xml` & `data_extraction_rules.xml`.

5. **R5 — Telugu (`te`) & Hindi (`hi`) Localization & Multi-Disability Accessibility**
   - Added `PreferredLanguage.TELUGU ("te")` alongside `HINDI ("hi")` and `ENGLISH ("en")`.
   - Added localized string tables `app/src/main/res/values-te/strings.xml` and `app/src/main/res/values-hi/strings.xml`.
   - Wired `ThemeHelper.applyUserLocale` via `AppCompatDelegate.setApplicationLocales` so language switches update UI strings, TTS voice locale, and STT recognition locale together.

6. **NFR — Automated Tests & One-Command Setup**
   - Added 5 new unit test suites + expanded `AccessibilityProfileManagerTest` (total **26 JVM unit tests**).
   - Added one-command build/test/launch scripts: `setup_and_build.bat` (Windows), `setup_and_build.ps1` (PowerShell), `setup_and_build.sh` (macOS/Linux).

---

## 2. Build & Automated Test Results

- **Command Executed:** `.\setup_and_build.bat` (runs `gradlew.bat testDebugUnitTest assembleDebug --no-daemon`)
- **Firebase Plugin:** `app/google-services.json` detected; `:app:processDebugGoogleServices` succeeded.
- **Gradle Result:** `BUILD SUCCESSFUL in 13s` (45 actionable tasks, 0 compilation errors).
- **APK Artifact:** `app/build/outputs/apk/debug/app-debug.apk`
- **Room Schema Export:** `app/schemas/com.senseconnect.app.data.local.SenseConnectDatabase/3.json` verified against `MIGRATION_2_3`.
- **Android Unit & Mock-HTTP Test Results (`testDebugUnitTest`): 44 / 44 PASSED, 0 FAILED, 0 SKIPPED**
  - `AccessControlManagerTest`: 3/3 passed
  - `AccessibilityProfileManagerTest`: 10/10 passed
  - `AiVoiceAssistantTest`: 8/8 passed
  - `CommunicationHelperTest`: 3/3 passed
  - `GeminiProxyClientMockHttpTest`: 6/6 passed (real in-process `ServerSocket` HTTP tests for `/health`, `/chat`, Bearer token, 429 quota, 503 missing key, 401 auth, invalid JSON, timeout, HTTPS enforcement)
  - `ObstacleGuidanceEngineTest`: 5/5 passed
  - `PreferredLanguageTest`: 1/1 passed
  - `SessionLocalePolicyTest`: 4/4 passed
  - `SosWorkflowHelperTest`: 3/3 passed
  - `ExampleUnitTest`: 1/1 passed
- **Python FastAPI Backend Test Results (`pytest -v`): 10 / 10 PASSED in 1.94s**
  - Verified `/health` (ok + secret non-leakage + degraded when key absent), `/chat` (context + structured actions + sensitive confirmation normalization + 422 validation + 503 missing key + 429 quota + 504 timeout + 429 rate-limit with `Retry-After`), and `/chat/stream` (SSE streaming).

---

## 3. Partially Completed / Hardware-Dependent Items & Remaining Blockers

| Area | Current State | Blocker / Next Verification Step |
| --- | --- | --- |
| **ESP32 Pendant GATT Telemetry (R1)** | BLE scanning (`PendantBleScanner`) and packet parsing (`DIST:xx,DIR:L\|C\|R`) are implemented and unit-tested. | Actual ESP32 GATT Service & Characteristic UUIDs and firmware packet verification require your physical ESP32 firmware details and hardware device. |
| **Carrier SMS & Phone Call Delivery (R3)** | SMS/Dialer Intents, GPS formatting, and countdown are implemented and unit-tested. | Actual SMS delivery and phone dialing require testing on a physical Android phone with an active SIM card and cellular signal. |
| **On-Device Runtime QA (R1–R5)** | All logic builds and passes host JVM unit tests. | No Android emulator or physical USB device was connected during this host build; run manual QA on a real Android phone for TalkBack/BrailleBack traversal, Telugu/Hindi TTS voice data, live `SpeechRecognizer` mic capture, GPS lock, and Firebase sign-in. |
| **Firebase Auth Console Setup** | `app/google-services.json` is now in place and processed by Gradle. | Verify **Email/Password** sign-in is enabled in Firebase Console for this project. Also add `app/google-services.json` to `.gitignore` if publishing source code publicly. |
| **Live Gemini AI Backend Proxy** | Python FastAPI backend (`backend/gemini-proxy/`) using official `google-genai` SDK + Android client (`GeminiProxyClient` with Keystore-encrypted URL storage, `/health` test, `/chat`, retry/cancel) + allowlisted RBAC router (`AssistantActionRouter`) are built and mock-API tested (10 FastAPI + 6 Android mock-HTTP + 8 router tests passing). | Deploy `backend/gemini-proxy/` to a public HTTPS host (Render/Cloud Run/Railway) with `GEMINI_API_KEY` set as a server secret, then configure its HTTPS URL via **AI Proxy Setup** or `local.properties`. Live end-to-end Gemini responses and physical phone microphone capture have not yet been executed on a real phone. |
| **System-Wide App Control / Auto-Enable TalkBack** | Not implemented (intentionally omitted). | Android security and Google Play `AccessibilityService` policies prohibit apps from silently enabling TalkBack or controlling arbitrary third-party apps without explicit Play-reviewed accessibility disclosures. Voice control covers SenseConnect's own allowlisted actions and opens Android's Accessibility Settings when system configuration is needed. |

---

## 4. Dependencies, Permissions & Setup Reference

### Key Dependencies (`gradle/libs.versions.toml`)
- `com.google.android.gms:play-services-mlkit-text-recognition:19.0.2`
- `com.google.firebase:firebase-bom:35.3.0` + `firebase-auth`
- `androidx.room:room-runtime:2.8.5` + `room-compiler:2.8.5`
- `androidx.lifecycle:lifecycle-viewmodel / livedata / runtime:2.11.1`
- `com.google.android.material:material:1.14.0`, `androidx.appcompat:appcompat:1.7.1`, `androidx.exifinterface:exifinterface:1.4.2`

### Declared Permissions (`AndroidManifest.xml` — Requested Just-in-Time Only)
- `INTERNET` (Firebase Auth)
- `CAMERA` (Vision OCR & Obstacle Camera Check — RBAC gated)
- `RECORD_AUDIO` (Communication Speech-to-Text — RBAC gated)
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` (SOS GPS opt-in & Android 8–11 BLE scan — RBAC gated)
- `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` (Android 12+ ESP32 BLE scan) & legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` (`maxSdkVersion="30"`)
- `VIBRATE` (Accessible haptic feedback & SOS/Obstacle alerts)

### One-Command Build, Test & Launch
- **Windows (Command Prompt / PowerShell):**
  - Build & run all unit tests: `.\setup_and_build.bat`
  - Build, test, install & launch on connected Android device: `.\setup_and_build.bat --launch`
- **macOS / Linux:**
  - Build & test: `./setup_and_build.sh`
  - Build, test & launch: `./setup_and_build.sh --launch`

### Physical Device Testing Checklist
1. Register a new account → verify redirect to `DisabilityOnboardingActivity` → pick multiple disabilities + **Telugu** or **Hindi** → confirm UI translates and personalized `MainActivity` loads.
2. Open **Vision Assist** → capture printed text → confirm OCR + TTS + Save Scan.
3. Open **Obstacle & Navigation** → verify Compass heading → switch to **Simulation Mode** → slide distance into Caution/Warning/Danger and Left/Ahead/Right → confirm voice & haptic alerts; test **Scan BLE Pendant** with Bluetooth on.
4. Open **Communication Bridge** → test **Speech to Text** (grant mic permission), **Text to Speech** + **Show Full-Screen**, and **Sign & Visual Cards**.
5. Open **Emergency SOS** → add a contact → toggle GPS location → run 5-second countdown (test Cancel once, then let it finish to inspect pre-filled SMS & Dialer actions).
6. Open **Account & Security** → switch role to **Caregiver** → confirm Camera OCR, Obstacle Camera Check, Mic STT, SOS Trigger, and Settings edits are blocked by RBAC while viewing contacts/profile still works → switch back to **Primary User** and test Sign Out + returning Sign In.
