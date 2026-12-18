# SenseConnect — Personalized Accessibility Ecosystem (Android + Secure Gemini Proxy)

**Package:** `com.senseconnect.app` | **Android:** Java 11, XML Layouts, Material 3 (`minSdk 26`, `targetSdk 36`)  
**Backend Proxy:** Python 3.11+, FastAPI, Official Google Gen AI SDK (`google-genai`)

SenseConnect is an accessibility-first Android companion designed for people with visual, hearing, speech, mobility, deafblind, and cognitive/learning disabilities—preserving full offline usability for core assistive tools while adding a secure conversational Gemini AI Voice Assistant.

---

## Key Features

- **Firebase Authentication & Multi-User Isolation:** Email/password registration, login, verification, password recovery, Android Keystore AES-256-GCM encrypted session storage (`SecurePreferences`), and automatic **English reset on logout** (`SessionLocalePolicy`) without deleting any user's Room profile.
- **Disability Onboarding & Dynamic Personalized Dashboard:** Multi-step onboarding supporting 8 disability profiles simultaneously, persisted in Room (`SenseConnectDatabase` v1 → v2 → v3 non-destructive migrations). Dynamically prioritizes tools, contrast, font scaling (1.0x–1.5x), haptics, simplified layouts, and spoken guidance.
- **AI Live Voice Assistant (Gemini via Secure FastAPI Proxy):** Voice-first conversational assistant pinned #1 for Blind/Low Vision profiles, powered by `backend/gemini-proxy/` using the official `google-genai` SDK (`gemini-2.5-flash`). Enforces a strict allowlisted action router (`AssistantActionRouter`), RBAC preservation, mandatory confirmation for sensitive actions (SOS, emergency messages, modifying emergency contacts, changing account role), retry/cancel/mute controls, and honest execution checks.
- **Vision Assist (OCR + TTS):** Full-resolution `FileProvider` camera capture, ML Kit Latin OCR, auto-read TTS, copy, offline scan history, RBAC camera guard, and automatic temp image cleanup.
- **R1 — Obstacle Detection & Navigation:** Proximity zones, directional avoidance alerts, voice/haptic guidance, Android compass heading, BLE ESP32 pendant scanner (`PendantBleScanner`), camera brightness/edge check, and a clearly labeled Simulation Mode.
- **R2 — Communication Conversion:** Speech-to-Text live captions (`en-US`, `hi-IN`, `te-IN`), Text-to-Speech + quick phrases + full-screen visual cards, and 6 Sign & Gesture visual cards.
- **R3 — Emergency Help (SOS):** Room-persisted trusted contacts, explicit opt-in GPS coordinates, 5-second cancellable countdown, and SMS/Dialer dispatch.
- **R4 — Role-Based Access Control (RBAC):** `PRIMARY_USER` vs `CAREGIVER` roles enforced across Camera, Microphone, Location, SOS, Settings, and AI Assistant actions.
- **R5 — Telugu (`te`), Hindi (`hi`), and English (`en`) Localization:** Live UI, TTS, and STT language switching.

---

## Quick Start (One-Command Build & Test)

### 1. Android App
- Place your Firebase `google-services.json` at `app/google-services.json` (gitignored) and enable **Email/Password** in Firebase Console.
- Run build + all 44 Android unit & mock-HTTP tests:
  - **Windows:** `.\setup_and_build.bat` (add `--launch` to install and open on a connected Android phone)
  - **macOS / Linux:** `./setup_and_build.sh` (add `--launch` to install and open)

### 2. Secure Gemini FastAPI Backend Proxy
Never put `GEMINI_API_KEY` in Android source, Gradle files, or GitHub. Run or deploy the proxy server instead:

```powershell
cd backend\gemini-proxy
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env
# Edit .env and set GEMINI_API_KEY=your_gemini_developer_api_key
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Run backend automated tests (10 mock API tests, no live API key required):
```powershell
cd backend\gemini-proxy
.\.venv\Scripts\python.exe -m pytest -v
```

### 3. Connect Android App to Backend Proxy
- **Public HTTPS Hosting (Recommended — Render / Cloud Run / Railway):** Deploy `backend/gemini-proxy` using `render.yaml`, `Dockerfile`, or `Procfile` with `GEMINI_API_KEY` configured as a server secret. See [backend/gemini-proxy/README.md](backend/gemini-proxy/README.md).
- **Configure URL in Android (choose either):**
  1. In the app: open **AI Voice Assistant → AI Proxy Setup**, paste your HTTPS URL (e.g. `https://senseconnect-gemini-proxy.onrender.com`), tap **Test Connection** (`/health`), and tap **Save** (stored encrypted via Android Keystore).
  2. At build time: add `senseconnect.ai.proxy.url=https://senseconnect-gemini-proxy.onrender.com` to `local.properties` (gitignored).
  - For Android Emulator testing against a local proxy on your PC: use `http://10.0.2.2:8000`.

---

## Documentation

- [REQUIREMENTS.md](REQUIREMENTS.md) — 42-point mandatory requirement traceability matrix & verification evidence
- [PHASE_REPORT.md](PHASE_REPORT.md) — Phase report, build/test outputs, hardware dependencies, and manual phone QA checklist
- [backend/gemini-proxy/README.md](backend/gemini-proxy/README.md) — FastAPI backend endpoints and public HTTPS deployment steps
