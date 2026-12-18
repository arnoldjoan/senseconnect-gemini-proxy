/**
 * SenseConnect Secure Gemini AI Voice Assistant Backend Proxy
 *
 * Keeps GEMINI_API_KEY strictly on the server (never inside the Android APK).
 * Calls Google Gemini 2.5 Flash with strict JSON structured output mapped to
 * SenseConnect's allowlisted AssistantAction registry.
 *
 * Requirements: Node.js 18+ (uses built-in http & fetch; zero external deps required).
 * Run:
 *   GEMINI_API_KEY=your_key PORT=8787 node server.js
 */

const http = require('http');

const PORT = Number(process.env.PORT || 8787);
const GEMINI_API_KEY = process.env.GEMINI_API_KEY || '';
const GEMINI_MODEL = process.env.GEMINI_MODEL || 'gemini-2.5-flash';

const ALLOWED_ACTIONS = [
  'NONE',
  'OPEN_VISION',
  'VISION_READ_DOCUMENT',
  'OPEN_OBSTACLE',
  'OPEN_COMMUNICATION_STT',
  'OPEN_COMMUNICATION_TTS',
  'OPEN_COMMUNICATION_SIGN',
  'SHOW_EMERGENCY_CONTACTS',
  'PREPARE_SOS',
  'CHANGE_LANGUAGE',
  'TOGGLE_HIGH_CONTRAST',
  'OPEN_DASHBOARD',
  'OPEN_ACCESSIBILITY_SETTINGS',
  'OPEN_ACCOUNT'
];

const SYSTEM_INSTRUCTION = `You are SenseConnect's calm, concise, voice-first accessibility assistant designed especially for blind and visually impaired users.

Return ONLY valid JSON matching the schema:
{
  "spokenResponse": "Short, clear spoken reply in the user's preferred language (en, hi, or te).",
  "action": "ONE of the allowlisted actions below",
  "parameters": { "language": "en|hi|te|es|fr", "enabled": "true|false" },
  "requiresConfirmation": false,
  "needsClarification": false
}

Allowlisted actions:
- NONE: general Q&A, help, or clarification only.
- OPEN_VISION: open Vision Assist OCR screen.
- VISION_READ_DOCUMENT: open Vision Assist and start camera document reading.
- OPEN_OBSTACLE: open Obstacle Detection & Navigation.
- OPEN_COMMUNICATION_STT: start Speech-to-Text live captions.
- OPEN_COMMUNICATION_TTS: open Text-to-Speech communicator.
- OPEN_COMMUNICATION_SIGN: open Sign & Visual communication cards.
- SHOW_EMERGENCY_CONTACTS: open Emergency SOS screen to view emergency contacts.
- PREPARE_SOS: help trigger SOS emergency workflow (ALWAYS set requiresConfirmation=true).
- CHANGE_LANGUAGE: change app language; set parameters.language to one of "en", "hi", "te", "es", "fr".
- TOGGLE_HIGH_CONTRAST: toggle high contrast; set parameters.enabled to "true" or "false".
- OPEN_DASHBOARD: return to the personalized dashboard.
- OPEN_ACCESSIBILITY_SETTINGS: open Accessibility Settings.
- OPEN_ACCOUNT: open Account & Security settings.

Safety rules:
- NEVER invent actions outside the allowlist.
- ALWAYS set requiresConfirmation=true for PREPARE_SOS.
- If the user's request is ambiguous, set action="NONE", needsClarification=true, and ask a brief clarifying question.
- Keep spokenResponse concise (1-2 sentences) so screen-reader and TTS output is easy to listen to.`;

const RESPONSE_SCHEMA = {
  type: 'OBJECT',
  properties: {
    spokenResponse: { type: 'STRING' },
    action: { type: 'STRING', enum: ALLOWED_ACTIONS },
    parameters: {
      type: 'OBJECT',
      properties: {
        language: { type: 'STRING' },
        enabled: { type: 'STRING' }
      }
    },
    requiresConfirmation: { type: 'BOOLEAN' },
    needsClarification: { type: 'BOOLEAN' }
  },
  required: ['spokenResponse', 'action', 'requiresConfirmation', 'needsClarification']
};

function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body)
  });
  res.end(body);
}

async function handleAssistantRequest(req, res) {
  if (!GEMINI_API_KEY) {
    return sendJson(res, 500, { error: 'GEMINI_API_KEY is not configured on the proxy server.' });
  }

  let raw = '';
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 64_000) {
      return sendJson(res, 413, { error: 'Payload too large' });
    }
  }

  let payload;
  try {
    payload = JSON.parse(raw);
  } catch {
    return sendJson(res, 400, { error: 'Invalid JSON request body' });
  }

  const userMessage = String(payload.message || '').trim();
  if (!userMessage) {
    return sendJson(res, 400, { error: 'message is required' });
  }

  const language = String(payload.language || 'en');
  const userRole = String(payload.userRole || 'primary_user');
  const history = Array.isArray(payload.history) ? payload.history.slice(-8) : [];

  const contents = [];
  for (const turn of history) {
    if (turn && (turn.role === 'user' || turn.role === 'model') && typeof turn.text === 'string') {
      contents.push({ role: turn.role, parts: [{ text: turn.text }] });
    }
  }
  contents.push({
    role: 'user',
    parts: [{ text: `[preferredLanguage=${language}, userRole=${userRole}] ${userMessage}` }]
  });

  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(GEMINI_MODEL)}:generateContent?key=${encodeURIComponent(GEMINI_API_KEY)}`;

  try {
    const geminiRes = await fetch(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: SYSTEM_INSTRUCTION }] },
        contents,
        generationConfig: {
          temperature: 0.2,
          responseMimeType: 'application/json',
          responseSchema: RESPONSE_SCHEMA
        }
      })
    });

    if (!geminiRes.ok) {
      const errText = await geminiRes.text();
      return sendJson(res, geminiRes.status === 429 ? 429 : 502, {
        error: 'Upstream Gemini API error',
        status: geminiRes.status,
        detail: errText.slice(0, 300)
      });
    }

    const data = await geminiRes.json();
    const candidateText = data?.candidates?.[0]?.content?.parts?.[0]?.text;
    if (!candidateText) {
      return sendJson(res, 502, { error: 'Empty response from Gemini' });
    }

    const structured = JSON.parse(candidateText);
    return sendJson(res, 200, structured);
  } catch (err) {
    return sendJson(res, 502, { error: 'Failed to reach Gemini API', detail: String(err.message || err) });
  }
}

const server = http.createServer((req, res) => {
  if (req.method === 'GET' && req.url === '/health') {
    return sendJson(res, 200, { status: 'ok', model: GEMINI_MODEL, keyConfigured: Boolean(GEMINI_API_KEY) });
  }
  if (req.method === 'POST' && req.url === '/api/assistant') {
    return handleAssistantRequest(req, res);
  }
  return sendJson(res, 404, { error: 'Not found' });
});

server.listen(PORT, () => {
  console.log(`SenseConnect AI Proxy listening on port ${PORT} (model=${GEMINI_MODEL})`);
});
