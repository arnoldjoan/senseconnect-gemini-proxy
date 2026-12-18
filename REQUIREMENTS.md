# SenseConnect — Mandatory Requirements Traceability Matrix (42 Points)

> **Integrity Rule:** No item is marked `COMPLETE` unless both the implementation and corresponding verification evidence exist. Hardware-dependent and physical-device-only checks are explicitly marked `IMPLEMENTED — PENDING DEVICE/HARDWARE VERIFICATION`.

---

## Summary Table

| ID | Category | Points | Software Implementation | Automated Unit Tests | Physical Device / Hardware Verification | Overall Status |
| --- | --- | :---: | --- | --- | --- | --- |
| **R1** | Obstacle Detection & Navigation | 10 | Implemented (Engine + Compass + BLE Scanner + Camera Scene Check + Simulation Mode) | 5/5 passed (`ObstacleGuidanceEngineTest`) | ESP32 BLE pendant & phone compass/camera pending physical device | **IMPLEMENTED — PENDING HARDWARE/DEVICE VERIFICATION** |
| **R2** | Communication Conversion | 9 | Implemented (STT Live Captions + TTS + Quick Phrases + Sign/Visual Cards + Conversation Log) | 3/3 passed (`CommunicationHelperTest`) + dashboard routing in `AccessibilityProfileManagerTest` | Live mic STT & TTS audio pending physical device | **IMPLEMENTED — PENDING DEVICE VERIFICATION** |
| **R3** | Emergency Help (SOS) | 7 | Implemented (Room Contacts + Opt-in GPS + 5s Cancellable Countdown + SMS/Dialer Dispatch) | 3/3 passed (`SosWorkflowHelperTest`) | Real carrier SMS/call delivery & live GPS lock pending physical phone | **IMPLEMENTED — PENDING DEVICE/CARRIER VERIFICATION** |
| **R4** | RBAC & Camera/Location Protection | 7 | Implemented (`UserRole`, `AccessControlManager`, `PermissionGuard`, JIT permissions, Keystore AES-256-GCM, temp capture cleanup) | 3/3 passed (`AccessControlManagerTest`) | Runtime OS permission dialogs pending device walkthrough | **IMPLEMENTED — UNIT-TESTED, PENDING DEVICE WALKTHROUGH** |
| **R5** | Telugu, Hindi & Full Disability Accessibility | 5 | Implemented (`values-te/strings.xml`, `values-hi/strings.xml`, `AppCompatDelegate` locale switching, logout English reset via `SessionLocalePolicy`, 8 disability profiles, Voice-first Blind AI Assistant, TalkBack/Braille/Haptic/Font Scale/High Contrast) | 15/15 passed (`PreferredLanguageTest` + `AccessibilityProfileManagerTest` + `SessionLocalePolicyTest`) | TalkBack & BrailleBack traversal + Telugu/Hindi TTS voice pack pending device | **IMPLEMENTED — UNIT-TESTED, PENDING DEVICE WALKTHROUGH** |
| **NFR** | Performance, Automated Tests & One-Command Setup | 4 | Implemented (`setup_and_build.bat`, `setup_and_build.ps1`, `setup_and_build.sh`, 44 Android JVM/mock-HTTP tests + 10 FastAPI backend tests, Room v1→v2→v3 migrations, background executors) | 44/44 Android + 10/10 FastAPI passed + full `assembleDebug` build succeeded | On-device launch (`--launch`) pending connected device | **COMPLETE (HOST BUILD & TESTS VERIFIED)** |

---

## Detailed Requirement-to-Feature Mapping

### R1 — Obstacle Detection and Navigation (10 Points)

| Sub-Requirement | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| Proximity zone classification & distance/direction guidance | `app/src/main/java/com/senseconnect/app/core/obstacle/ObstacleReading.java`<br>`app/src/main/java/com/senseconnect/app/core/obstacle/ObstacleGuidanceEngine.java` | `ObstacleGuidanceEngineTest.classifiesDistanceZonesAccurately`<br>`ObstacleGuidanceEngineTest.computesAvoidanceDirectionsSafely` | **Implemented & Unit-Tested** (`DANGER <=60cm`, `WARNING <=120cm`, `CAUTION <=200cm`, `CLEAR >200cm`, directional avoidance Left/Right/Stop). |
| Accessible voice & haptic alerts with anti-spam throttling | `ObstacleGuidanceEngine.shouldAnnounce`<br>`app/src/main/java/com/senseconnect/app/ui/obstacle/ObstacleNavigationActivity.java`<br>`TtsManager.java`, `HapticManager.java` | `ObstacleGuidanceEngineTest.throttlesIdenticalAlertsAndEscalatesImmediatelyOnZoneChange` | **Implemented & Unit-Tested** (immediate escalation on zone/direction change; 2.5s throttle otherwise; assertive `accessibilityLiveRegion`). |
| Device compass orientation & camera scene check | `ObstacleNavigationActivity.onSensorChanged` (`TYPE_ROTATION_VECTOR`)<br>`ObstacleNavigationActivity.analyzeCameraScene` (local ephemeral luminance + edge check) | `ObstacleGuidanceEngineTest.mapsCompassAzimuthToCardinals` | **Implemented; Device Test Pending** (requires physical sensors & camera). |
| Hardware ESP32 BLE sensor integration & telemetry parsing | `app/src/main/java/com/senseconnect/app/core/bluetooth/PendantBleScanner.java`<br>`ObstacleGuidanceEngine.parseTelemetryPacket` | `ObstacleGuidanceEngineTest.parsesValidAndMalformedBleTelemetryPackets` | **Implemented — Hardware Pending** (BLE scanner checks JIT BT permissions; ESP32 GATT characteristic UUIDs still depend on final pendant firmware). |
| Clear distinction between hardware & testable simulation | `activity_obstacle_navigation.xml` (`chipHardwareMode` vs `chipSimMode`, explicit `SIMULATED SENSOR INPUT` warning card) | Verified in `assembleDebug` & layout bindings | **Implemented & Build-Verified** (no false hardware verification claims). |

---

### R2 — Communication Conversion (9 Points)

| Sub-Requirement | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| Real Speech-to-Text (STT) live captions | `app/src/main/java/com/senseconnect/app/ui/communication/CommunicationActivity.java`<br>`app/src/main/java/com/senseconnect/app/core/communication/CommunicationHelper.java` | `CommunicationHelperTest.mapsPreferredLanguagesToSpeechLocaleTagsIncludingTeluguAndHindi`<br>`CommunicationHelperTest.mapsSpeechRecognizerErrorsToAccessibleMessages` | **Implemented; Device Mic Test Pending** (uses Android `SpeechRecognizer` with partial results, BCP-47 `te-IN`/`hi-IN`/`en-US`, JIT `RECORD_AUDIO` permission, RBAC enforcement). |
| Text-to-Speech (TTS) + Quick Phrases + Full-Screen Card | `CommunicationActivity.java` (TTS panel, quick phrase chips, `showFullScreenCard`)<br>`MainActivity.showQuickSpeakDialog` | `AccessibilityProfileManagerTest.speechProfilePromotesCommunicationTtsToTop` | **Implemented; Device Audio Test Pending** (reuses lifecycle-safe `TtsManager` + conversation log). |
| Sign & Visual Communication support | `app/src/main/java/com/senseconnect/app/core/communication/SignCard.java`<br>`CommunicationHelper.getSignCards`<br>`item_sign_card.xml` | `CommunicationHelperTest.providesPracticalSignCommunicationCards` | **Implemented & Unit-Tested** (6 structured sign/gesture cards with visual icons, gesture cues, full-screen readable display, and one-tap TTS). |

---

### R3 — Emergency Help / SOS (7 Points)

| Sub-Requirement | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| Trusted emergency contact persistence (Room v3) | `EmergencyContactEntity.java`<br>`EmergencyContactDao.java`<br>`SosRepository.java`<br>`SenseConnectDatabase.MIGRATION_2_3` | `SosWorkflowHelperTest.validatesContactNameAndPhoneNumber`<br>`SosWorkflowHelperTest.picksPrimaryContactOrFallsBackToFirst` | **Implemented & Unit-Tested** (add, set primary, remove, validated name/phone, exported schema `3.json`). |
| Explicit-permission GPS location sharing | `SosActivity.java` (`switchIncludeLocation`, `fetchSingleLocation` via `LocationManager`) | `SosWorkflowHelperTest.formatsSosMessageWithAndWithoutValidCoordinates` | **Implemented; Device GPS Test Pending** (location requested only when switch is enabled and permission granted; never background-tracked). |
| Accessible 5s cancellable SOS countdown & intent dispatch | `SosActivity.java` (`confirmAndStartCountdown`, `CountDownTimer`, `presentDispatchDialog`, `ACTION_SENDTO` `smsto:` & `ACTION_DIAL` `tel:`) | `AccessibilityProfileManagerTest.mobilityProfilePromotesSosAndLargeTouchTargets` | **Implemented — Carrier Delivery NOT Claimed/Tested** (explicit disclosure in UI that final SMS/Call send requires carrier/device confirmation). |

---

### R4 — Role-Based Access & Protection of Location and Camera (7 Points)

| Sub-Requirement | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| Role-Based Access Control (`PRIMARY_USER` vs `CAREGIVER`) | `UserRole.java`<br>`AccessControlManager.java`<br>`UserProfileEntity.role` (Room v3)<br>`AccountActivity.java` (role switcher) | `AccessControlManagerTest.primaryUserHasFullAssistiveCapabilities`<br>`AccessControlManagerTest.caregiverIsRestrictedFromCameraMicLocationAndMutations`<br>`AccessControlManagerTest.unknownRoleSafelyDefaultsToPrimaryUser` | **Implemented & Unit-Tested** (`CAREGIVER` blocked from Camera OCR, Camera Obstacle, Microphone STT, GPS Location, SOS Trigger, and Profile/Contact edits). |
| Just-in-time permission protection for Camera, Location, Mic, Bluetooth | `PermissionGuard.java`<br>Enforced in `VisionActivity`, `ObstacleNavigationActivity`, `CommunicationActivity`, `SosActivity` | Verified by static inspection & `AccessControlManagerTest` | **Implemented; Device Dialog Walkthrough Pending** (zero permissions requested on cold launch). |
| Secure authentication & privacy-aware data handling | `AuthRepository.java` (Firebase Auth)<br>`SecurePreferences.java` (Android Keystore AES-256-GCM)<br>`VisionActivity.cleanupTempCaptures()`<br>`backup_rules.xml`, `data_extraction_rules.xml` | `:app:processDebugGoogleServices` succeeded with `app/google-services.json` | **Implemented & Build-Verified** (no hardcoded secrets; temp camera JPEGs deleted on `VisionActivity.onDestroy()`; encrypted prefs excluded from backup). |

---

### R5 — Telugu, Hindi & Full Accessibility Support (5 Points)

| Sub-Requirement | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| Telugu (`te`) & Hindi (`hi`) UI + TTS + STT support | `PreferredLanguage.java`<br>`ThemeHelper.applyUserLocale`<br>`app/src/main/res/values-te/strings.xml`<br>`app/src/main/res/values-hi/strings.xml` | `PreferredLanguageTest.supportsTeluguHindiAndEnglishCodesAndLocales`<br>`CommunicationHelperTest.mapsPreferredLanguagesToSpeechLocaleTagsIncludingTeluguAndHindi` | **Implemented & Unit-Tested** (full UI switching via `AppCompatDelegate.setApplicationLocales` + TTS/STT locale alignment). |
| Full multi-disability personalization & accessibility semantics | `DisabilityOnboardingActivity.java`<br>`AccessibilityProfileManager.java`<br>`AccessibilitySettingsActivity.java`<br>`PersonalizedDashboardAdapter.java`<br>`ThemeHelper.java`, `HapticManager.java`, `WindowInsetsHelper.java` | `AccessibilityProfileManagerTest` (10/10 tests covering Blind/Low Vision, Deaf/HoH, Speech, Mobility, Deafblind, Cognitive, Multi-disability & overrides) | **Implemented & Unit-Tested; TalkBack/Braille Device Check Pending** (supports all 8 profiles, TalkBack headings/live regions/state descriptions, vector icons instead of emojis, high contrast overlay, 1.0x–1.5x font scale, 48–64dp touch targets). |

---

### NFR — Performance, Automated Tests & One-Command Setup (4 Points)

| Sub-Requirement | Implementation Location | Verification Evidence | Status |
| --- | --- | --- | --- |
| Performance & reliability | `AppExecutors.java` (off-UI disk IO & camera bitmap processing), single reusable ML Kit `TextRecognizer`, Room non-destructive migrations (`MIGRATION_1_2`, `MIGRATION_2_3`), lifecycle cleanup in `onPause`/`onDestroy` | `assembleDebug` clean; schema exports `1.json`, `2.json`, `3.json` verified | **COMPLETE** |
| Meaningful automated tests | 10 Android test classes (`AccessControlManagerTest`, `AccessibilityProfileManagerTest`, `AiVoiceAssistantTest`, `CommunicationHelperTest`, `GeminiProxyClientMockHttpTest`, `ObstacleGuidanceEngineTest`, `PreferredLanguageTest`, `SessionLocalePolicyTest`, `SosWorkflowHelperTest`, `ExampleUnitTest`) + FastAPI `backend/gemini-proxy/tests/test_api.py` | Android `testDebugUnitTest`: **44/44 passed**; Backend `pytest`: **10/10 passed** (54 total, 0 failures) | **COMPLETE** |
| One-command setup & verification | `setup_and_build.bat` (Windows), `setup_and_build.ps1` (PowerShell), `setup_and_build.sh` (macOS/Linux) | Executed `.\setup_and_build.bat` — exited code 0 (`BUILD SUCCESSFUL in 13s`) | **COMPLETE** |
| Complete documentation | `README.md`, `REQUIREMENTS.md`, `PHASE_REPORT.md`, `backend/gemini-proxy/README.md` | Files created & verified against build outputs | **COMPLETE** |

---

## Upgrade Features — Logout Language Reset & AI Live Voice Assistant

| Feature | Implementation Location | Automated Test Case | Status & Evidence |
| --- | --- | --- | --- |
| **Logout English Language Reset & Per-User Isolation** | `SessionLocalePolicy.java`, `ThemeHelper.java`, `SecurePreferences.java`, `AuthRepository.java`, `ProfileRepository.java`, `LauncherActivity.java`, `LoginActivity.java`, `RegisterActivity.java`, `ForgotPasswordActivity.java`, `AccountActivity.java`, `MainActivity.java` | `SessionLocalePolicyTest` (4/4 passed) | **Implemented & Unit-Tested; Device UI Walkthrough Pending** (unauthenticated screens always English; logout clears UI cache without touching Room rows; returning users restore their own profile). |
| **AI Live Voice Assistant + Python FastAPI Gemini Proxy** | Android: `VoiceAssistantActivity.java`, `activity_voice_assistant.xml`, `GeminiProxyClient.java` (Keystore-encrypted URL, `/health` test, `/chat`, retry/cancel), `AiResponseParser.java`, `AssistantAction.java`, `AssistantActionRouter.java`, `ConversationStateManager.java`<br>Backend: `backend/gemini-proxy/app/main.py`, `gemini_service.py` (official `google-genai` SDK), `schemas.py`, `rate_limit.py`, `Dockerfile`, `render.yaml`, `Procfile` | Android: `AiVoiceAssistantTest` (8/8), `GeminiProxyClientMockHttpTest` (6/6), `AccessibilityProfileManagerTest` (10/10)<br>Backend: `backend/gemini-proxy/tests/test_api.py` (10/10 passed in 1.94s) | **Implemented & Mock-API Verified — Live Gemini & Physical Mic Pending Deployed HTTPS Proxy + Device QA** (no API keys in APK/repo; RBAC enforced; SOS, emergency messages, contact edits, and role changes always require explicit confirmation; honest execution verification). |
