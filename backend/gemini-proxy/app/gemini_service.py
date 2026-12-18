import json
import os
from typing import Dict, Iterator, List, Optional

from google import genai
from google.genai import errors as genai_errors
from google.genai import types

from .schemas import (
    SENSITIVE_CONFIRMATION_ACTIONS,
    AllowedAction,
    ChatRequest,
    ChatResponse,
    GeminiStructuredOutput,
)

SYSTEM_INSTRUCTION = """You are SenseConnect's calm, concise, voice-first accessibility assistant designed for blind and visually impaired users.

Return ONLY valid JSON matching the schema:
- spokenResponse: 1-2 short, clear sentences in the user's preferred language (English 'en', Hindi 'hi', or Telugu 'te').
- action: ONE value from the allowlisted enum below.
- parameters: optional object with "language" ("en"|"hi"|"te"|"es"|"fr") or "enabled" ("true"|"false").
- requiresConfirmation: boolean.
- needsClarification: boolean.

Allowlisted SenseConnect app actions ONLY:
- NONE: general Q&A, accessibility tips, or asking for clarification.
- OPEN_VISION: open Vision Assist OCR screen.
- VISION_READ_DOCUMENT: open Vision Assist and start camera capture to read a document.
- OPEN_OBSTACLE: open Obstacle Detection & Navigation.
- OPEN_COMMUNICATION_STT: open Communication Bridge on Speech-to-Text live captions.
- OPEN_COMMUNICATION_TTS: open Communication Bridge on Text-to-Speech.
- OPEN_COMMUNICATION_SIGN: open Communication Bridge on Sign & Visual cards.
- SHOW_EMERGENCY_CONTACTS: view configured emergency contacts (read-only).
- PREPARE_SOS: help trigger emergency SOS (ALWAYS requiresConfirmation=true).
- SEND_EMERGENCY_MESSAGE: help send an emergency message via SOS (ALWAYS requiresConfirmation=true).
- MANAGE_EMERGENCY_CONTACTS: open emergency contact editor (ALWAYS requiresConfirmation=true).
- CHANGE_ACCOUNT_ROLE: open account role settings to change access role (ALWAYS requiresConfirmation=true).
- CHANGE_LANGUAGE: change app language (parameters.language = en|hi|te|es|fr).
- TOGGLE_HIGH_CONTRAST: toggle high contrast (parameters.enabled = true|false).
- OPEN_DASHBOARD: return to the personalized dashboard.
- OPEN_ACCESSIBILITY_SETTINGS: open Accessibility Settings.
- OPEN_ACCOUNT: open Account & Security screen.

Strict safety and honesty rules:
1. NEVER claim to have already sent an SMS, placed a phone call, or controlled apps outside SenseConnect.
2. NEVER invent actions outside the enum allowlist.
3. ALWAYS set requiresConfirmation=true for PREPARE_SOS, SEND_EMERGENCY_MESSAGE, MANAGE_EMERGENCY_CONTACTS, and CHANGE_ACCOUNT_ROLE.
4. If the user's request is ambiguous, set action="NONE", needsClarification=true, and ask a brief clarifying question.
5. Keep responses concise and easy to hear via Text-to-Speech or TalkBack.
"""


class ProxyServiceError(Exception):
    def __init__(self, status_code: int, code: str, message: str) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.code = code
        self.message = message


class GeminiService:
    """Official Google Gen AI SDK wrapper reading GEMINI_API_KEY only from env."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ) -> None:
        self._explicit_api_key = api_key
        self.model = model or os.environ.get("GEMINI_MODEL", "gemini-2.5-flash")
        self._client: Optional[genai.Client] = None

    @property
    def api_key(self) -> str:
        if self._explicit_api_key is not None:
            return self._explicit_api_key.strip()
        return os.environ.get("GEMINI_API_KEY", "").strip()

    def is_configured(self) -> bool:
        return bool(self.api_key)

    def _get_client(self) -> genai.Client:
        key = self.api_key
        if not key:
            raise ProxyServiceError(
                status_code=503,
                code="API_KEY_MISSING",
                message="GEMINI_API_KEY is not configured on the backend server.",
            )
        if self._client is None:
            self._client = genai.Client(api_key=key)
        return self._client

    def _build_contents(self, request: ChatRequest) -> List[types.Content]:
        contents: List[types.Content] = []
        for turn in request.history[-8:]:
            contents.append(
                types.Content(
                    role=turn.role,
                    parts=[types.Part.from_text(text=turn.text)],
                )
            )
        user_prompt = (
            f"[preferredLanguage={request.language}, userRole={request.userRole}] "
            f"{request.message}"
        )
        contents.append(
            types.Content(
                role="user",
                parts=[types.Part.from_text(text=user_prompt)],
            )
        )
        return contents

    def generate_chat(self, request: ChatRequest) -> ChatResponse:
        client = self._get_client()
        config = types.GenerateContentConfig(
            system_instruction=SYSTEM_INSTRUCTION,
            temperature=0.2,
            response_mime_type="application/json",
            response_schema=GeminiStructuredOutput,
        )
        try:
            response = client.models.generate_content(
                model=self.model,
                contents=self._build_contents(request),
                config=config,
            )
        except genai_errors.APIError as exc:
            status = getattr(exc, "code", 502) or 502
            if status == 429:
                raise ProxyServiceError(
                    status_code=429,
                    code="QUOTA_EXCEEDED",
                    message="Gemini API rate limit or quota exceeded. Please try again shortly.",
                ) from exc
            if status in (401, 403):
                raise ProxyServiceError(
                    status_code=502,
                    code="UPSTREAM_AUTH_ERROR",
                    message="Upstream Gemini API credentials were rejected by Google.",
                ) from exc
            raise ProxyServiceError(
                status_code=502,
                code="UPSTREAM_API_ERROR",
                message="Upstream Gemini API request failed.",
            ) from exc
        except Exception as exc:
            raise ProxyServiceError(
                status_code=502,
                code="UPSTREAM_ERROR",
                message="Unable to contact Gemini Developer API.",
            ) from exc

        raw_text = (getattr(response, "text", None) or "").strip()
        if not raw_text:
            raise ProxyServiceError(
                status_code=502,
                code="EMPTY_RESPONSE",
                message="Gemini returned an empty response.",
            )

        return self._validate_and_normalize(raw_text)

    def stream_chat(self, request: ChatRequest) -> Iterator[str]:
        """Streams conversational reply text chunks via official google-genai SDK."""
        client = self._get_client()
        config = types.GenerateContentConfig(
            system_instruction=(
                "You are SenseConnect's concise voice accessibility assistant. "
                f"Respond clearly in 1-3 short sentences in language={request.language}."
            ),
            temperature=0.3,
        )
        try:
            stream = client.models.generate_content_stream(
                model=self.model,
                contents=self._build_contents(request),
                config=config,
            )
            for chunk in stream:
                text = getattr(chunk, "text", None)
                if text:
                    yield text
        except genai_errors.APIError as exc:
            status = getattr(exc, "code", 502) or 502
            if status == 429:
                raise ProxyServiceError(429, "QUOTA_EXCEEDED", "Gemini API quota exceeded.") from exc
            raise ProxyServiceError(502, "UPSTREAM_API_ERROR", "Upstream Gemini stream failed.") from exc

    def _validate_and_normalize(self, raw_json: str) -> ChatResponse:
        try:
            parsed = GeminiStructuredOutput.model_validate(json.loads(raw_json))
        except Exception as exc:
            raise ProxyServiceError(
                status_code=502,
                code="INVALID_MODEL_OUTPUT",
                message="Upstream model returned invalid structured JSON.",
            ) from exc

        params: Dict[str, str] = {}
        if parsed.parameters is not None:
            if parsed.parameters.language:
                params["language"] = parsed.parameters.language.strip()
            if parsed.parameters.enabled:
                params["enabled"] = parsed.parameters.enabled.strip()

        requires_confirm = (
            parsed.requiresConfirmation
            or parsed.action in SENSITIVE_CONFIRMATION_ACTIONS
        )

        return ChatResponse(
            spokenResponse=parsed.spokenResponse.strip(),
            action=parsed.action,
            parameters=params,
            requiresConfirmation=requires_confirm,
            needsClarification=parsed.needsClarification,
            model=self.model,
        )
