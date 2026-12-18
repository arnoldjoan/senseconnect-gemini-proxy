# SenseConnect Secure Gemini Developer API Proxy (FastAPI)

Lightweight Python **FastAPI** backend proxy using the official **Google Gen AI SDK (`google-genai`)**. Keeps `GEMINI_API_KEY` strictly on the server—never inside the Android APK, Gradle scripts, or GitHub repository.

## Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/health` | Returns service health, configured Gemini model, and boolean `apiKeyConfigured` (never leaks key). |
| `POST` | `/chat` | Structured JSON conversation endpoint returning `{ spokenResponse, action, parameters, requiresConfirmation, needsClarification, model }`. |
| `POST` | `/chat/stream` | Server-Sent Events (`text/event-stream`) streaming text endpoint via `generate_content_stream`. |
| `POST` | `/api/assistant` | Backwards-compatible alias for `/chat`. |

## Local Development

```powershell
cd backend\gemini-proxy
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env
# Edit .env and set GEMINI_API_KEY=your_real_key
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

Verify locally:
```powershell
curl http://127.0.0.1:8000/health
```

## Public HTTPS Deployment

### Option A — Render (Free/Starter HTTPS)
1. Push repository (confirm `.env` is ignored by `.gitignore`).
2. Create a new **Web Service** on [Render](https://render.com/) pointing to `backend/gemini-proxy` (or use `render.yaml`).
3. Build command: `pip install -r requirements.txt`
4. Start command: `uvicorn app.main:app --host 0.0.0.0 --port $PORT`
5. Add secret environment variable `GEMINI_API_KEY` in the Render dashboard.
6. Copy the generated HTTPS URL (e.g. `https://senseconnect-gemini-proxy.onrender.com`) into **SenseConnect → AI Voice Assistant → AI Proxy Setup** (or `local.properties` as `senseconnect.ai.proxy.url=...`).

### Option B — Google Cloud Run (Docker HTTPS)
```bash
cd backend/gemini-proxy
gcloud run deploy senseconnect-gemini-proxy \
  --source . \
  --region asia-south1 \
  --allow-unauthenticated \
  --set-env-vars GEMINI_MODEL=gemini-3.8-flash,RATE_LIMIT_PER_MINUTE=30 \
  --set-secrets GEMINI_API_KEY=GEMINI_API_KEY:latest
```

### Option C — Railway / Fly.io
Use the included `Dockerfile` or `Procfile`, set `GEMINI_API_KEY` in platform secrets, and copy the public HTTPS URL into SenseConnect.

## Automated Tests

```powershell
cd backend\gemini-proxy
pytest -v
```
