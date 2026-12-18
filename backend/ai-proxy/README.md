# SenseConnect Secure AI Backend Proxy

This lightweight Node.js (18+) proxy keeps `GEMINI_API_KEY` completely off the Android device and APK while calling **Google Gemini (`gemini-2.5-flash`)** with structured JSON outputs validated against SenseConnect's allowlisted action schema.

## Quick Local Start (Android Emulator)
1. Get a Gemini API key from [Google AI Studio](https://aistudio.google.com/).
2. Run locally:
   - PowerShell:
     ```powershell
     $env:GEMINI_API_KEY="YOUR_KEY"; node server.js
     ```
   - Bash:
     ```bash
     GEMINI_API_KEY="YOUR_KEY" node server.js
     ```
3. In the Android project's `local.properties` (never committed), add:
   ```properties
   senseconnect.ai.proxy.url=http://10.0.2.2:8787/api/assistant
   ```
   Or configure the endpoint directly inside **SenseConnect → AI Voice Assistant → Configure AI Proxy**.

## Production Deployment (HTTPS Required)
- Deploy `backend/ai-proxy` to Cloud Run, Render, Fly.io, or Firebase Cloud Functions with `GEMINI_API_KEY` stored as a secret environment variable.
- Verify the incoming `Authorization: Bearer <firebase-id-token>` header with `firebase-admin` before calling Gemini in production.
- Set `senseconnect.ai.proxy.url=https://your-service.example.com/api/assistant` in `local.properties`.
- **Optional Future Upgrade (Gemini Live Bidirectional Audio):** Mint short-lived Gemini Live ephemeral tokens on this proxy endpoint so Android can open a direct WSS Live API session without embedding long-lived keys.
