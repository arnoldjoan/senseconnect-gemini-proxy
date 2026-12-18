import json
import logging
import os
import re
from typing import Dict, Iterator, List, Optional, Sequence, Tuple

from google import genai
from google.genai import errors as genai_errors
from google.genai import types

from .schemas import (
    SENSITIVE_CONFIRMATION_ACTIONS,
    ChatRequest,
    ChatResponse,
    GeminiStructuredOutput,
)

logger = logging.getLogger("senseconnect.proxy.gemini")

DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
DEFAULT_FALLBACK_MODELS: Tuple[str, ...] = (
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-flash-latest",
    "gemini-2.5-flash-lite",
)

_SECRET_PATTERNS = (
    re.compile(r"AIza[0-9A-Za-z\-_]{20,}"),
    re.compile(r"(?i)bearer\s+[A-Za-z0-9\-._~+/]+=*"),
    re.compile(r"(?i)(api[_-]?key|key)\s*[=:]\s*[^\s&\"']+"),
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


def normalize_model_id(raw_model: Optional[str]) -> str:
    """Strips whitespace and any leading 'models/' prefix so SDK URLs never double-prefix."""
    cleaned = (raw_model or "").strip()
    if cleaned.lower().startswith("models/"):
        cleaned = cleaned[len("models/") :].strip()
    return cleaned or DEFAULT_GEMINI_MODEL


def sanitize_diagnostic(text: Optional[str], max_len: int = 240) -> str:
    """Redacts any accidental API keys or tokens before writing diagnostic logs."""
    if not text:
        return ""
    cleaned = str(text).replace("\n", " ").replace("\r", " ").strip()
    for pattern in _SECRET_PATTERNS:
        cleaned = pattern.sub("[REDACTED]", cleaned)
    if len(cleaned) > max_len:
        return cleaned[:max_len] + "..."
    return cleaned


class ProxyServiceError(Exception):
    def __init__(
        self,
        status_code: int,
        code: str,
        message: str,
        upstream_status: Optional[int] = None,
        diagnostic: str = "",
    ) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.code = code
        self.message = message
        self.upstream_status = upstream_status
        self.diagnostic = sanitize_diagnostic(diagnostic)


class GeminiService:
    """Official Google Gen AI SDK wrapper reading GEMINI_API_KEY only from env.

    Defaults to the active Gemini Flash model (gemini-3.8-flash), normalizes model IDs,
    and automatically recovers from retired/unavailable 404 model IDs using an explicit
    fallback list plus official client.models.list() discovery.
    """

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
        fallback_models: Optional[Sequence[str]] = None,
    ) -> None:
        self._explicit_api_key = api_key
        env_model = os.environ.get("GEMINI_MODEL", DEFAULT_GEMINI_MODEL)
        self.configured_model = normalize_model_id(model if model is not None else env_model)
        self.active_model = self.configured_model

        if fallback_models is not None:
            raw_fallbacks = list(fallback_models)
        else:
            env_fallbacks = os.environ.get("GEMINI_FALLBACK_MODELS", "").strip()
            if env_fallbacks:
                raw_fallbacks = [m.strip() for m in env_fallbacks.split(",") if m.strip()]
            else:
                raw_fallbacks = list(DEFAULT_FALLBACK_MODELS)

        self.fallback_models: List[str] = []
        for candidate in raw_fallbacks:
            norm = normalize_model_id(candidate)
            if norm not in self.fallback_models:
                self.fallback_models.append(norm)

        self._client: Optional[genai.Client] = None

    @property
    def model(self) -> str:
        return self.active_model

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

    def _candidate_models(self) -> List[str]:
        ordered: List[str] = []
        for candidate in [self.active_model, self.configured_model, *self.fallback_models]:
            norm = normalize_model_id(candidate)
            if norm and norm not in ordered:
                ordered.append(norm)
        return ordered

    def _discover_available_flash_model(
        self, client: genai.Client, already_tried: Sequence[str]
    ) -> Optional[str]:
        """Queries Google Gen AI SDK models.list() to locate an active Flash model if static IDs 404."""
        tried = set(already_tried)
        preferred: List[str] = []
        secondary: List[str] = []
        try:
            for item in client.models.list():
                name = normalize_model_id(getattr(item, "name", None))
                if not name or name in tried:
                    continue
                methods = getattr(item, "supported_actions", None) or getattr(
                    item, "supported_generation_methods", None
                )
                if methods and not any("generatecontent" in str(m).lower() for m in methods):
                    continue
                lower = name.lower()
                if "gemini" not in lower or "embedding" in lower or "tts" in lower or "image" in lower:
                    continue
                if "flash" in lower:
                    preferred.append(name)
                else:
                    secondary.append(name)
        except Exception as exc:
            logger.warning(
                "model_discovery_failed error_type=%s detail=%s",
                type(exc).__name__,
                sanitize_diagnostic(str(exc)),
            )
            return None

        if preferred:
            # Prefer highest version / newest flash model lexicographically
            preferred.sort(reverse=True)
            return preferred[0]
        if secondary:
            secondary.sort(reverse=True)
            return secondary[0]
        return None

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

    def _raise_for_api_error(self, exc: genai_errors.APIError, attempted_model: str) -> None:
        upstream_code = getattr(exc, "code", None)
        upstream_status = getattr(exc, "status", None) or ""
        safe_reason = sanitize_diagnostic(getattr(exc, "message", None) or str(exc))
        diagnostic = f"model={attempted_model} upstream_code={upstream_code} upstream_status={upstream_status} detail={safe_reason}"

        if upstream_code == 429:
            raise ProxyServiceError(
                status_code=429,
                code="QUOTA_EXCEEDED",
                message="Gemini API rate limit or quota exceeded. Please try again shortly.",
                upstream_status=429,
                diagnostic=diagnostic,
            ) from exc
        if upstream_code in (401, 403):
            raise ProxyServiceError(
                status_code=502,
                code="UPSTREAM_AUTH_ERROR",
                message="Upstream Gemini API credentials were rejected by Google.",
                upstream_status=upstream_code,
                diagnostic=diagnostic,
            ) from exc
        if upstream_code == 404:
            raise ProxyServiceError(
                status_code=502,
                code="UPSTREAM_MODEL_NOT_FOUND",
                message=(
                    f"Configured Gemini model '{attempted_model}' was not found (HTTP 404). "
                    "Update GEMINI_MODEL to an active Gemini Flash model."
                ),
                upstream_status=404,
                diagnostic=diagnostic,
            ) from exc
        if upstream_code == 400:
            raise ProxyServiceError(
                status_code=502,
                code="UPSTREAM_INVALID_REQUEST",
                message="Upstream Gemini API rejected the request payload.",
                upstream_status=400,
                diagnostic=diagnostic,
            ) from exc
        raise ProxyServiceError(
            status_code=502,
            code="UPSTREAM_API_ERROR",
            message="Upstream Gemini API request failed.",
            upstream_status=upstream_code if isinstance(upstream_code, int) else 502,
            diagnostic=diagnostic,
        ) from exc

    def generate_chat(self, request: ChatRequest) -> ChatResponse:
        client = self._get_client()
        contents = self._build_contents(request)
        config = types.GenerateContentConfig(
            system_instruction=SYSTEM_INSTRUCTION,
            temperature=0.2,
            response_mime_type="application/json",
            response_schema=GeminiStructuredOutput,
        )

        candidates = self._candidate_models()
        tried: List[str] = []
        last_404_error: Optional[genai_errors.APIError] = None
        response = None
        used_model = self.active_model

        idx = 0
        discovered_once = False
        while idx < len(candidates):
            candidate = candidates[idx]
            idx += 1
            tried.append(candidate)
            try:
                response = client.models.generate_content(
                    model=candidate,
                    contents=contents,
                    config=config,
                )
                used_model = candidate
                if candidate != self.active_model:
                    logger.info(
                        "switched_active_model previous=%s active=%s",
                        self.active_model,
                        candidate,
                    )
                    self.active_model = candidate
                break
            except genai_errors.APIError as exc:
                upstream_code = getattr(exc, "code", None)
                if upstream_code == 404:
                    last_404_error = exc
                    logger.warning(
                        "upstream_model_404 model=%s status=%s detail=%s",
                        candidate,
                        getattr(exc, "status", ""),
                        sanitize_diagnostic(getattr(exc, "message", None) or str(exc)),
                    )
                    if idx >= len(candidates) and not discovered_once:
                        discovered_once = True
                        discovered = self._discover_available_flash_model(client, tried)
                        if discovered:
                            logger.info("discovered_available_model model=%s", discovered)
                            candidates.append(discovered)
                    continue
                self._raise_for_api_error(exc, candidate)
            except Exception as exc:
                raise ProxyServiceError(
                    status_code=502,
                    code="UPSTREAM_ERROR",
                    message="Unable to contact Gemini Developer API.",
                    diagnostic=f"model={candidate} error_type={type(exc).__name__} detail={sanitize_diagnostic(str(exc))}",
                ) from exc

        if response is None:
            if last_404_error is not None:
                self._raise_for_api_error(last_404_error, tried[-1] if tried else self.active_model)
            raise ProxyServiceError(
                status_code=502,
                code="EMPTY_RESPONSE",
                message="Gemini returned no response.",
            )

        raw_text = (getattr(response, "text", None) or "").strip()
        if not raw_text:
            raise ProxyServiceError(
                status_code=502,
                code="EMPTY_RESPONSE",
                message="Gemini returned an empty response.",
                diagnostic=f"model={used_model}",
            )

        return self._validate_and_normalize(raw_text, used_model)

    def stream_chat(self, request: ChatRequest) -> Iterator[str]:
        """Streams conversational reply text chunks via official google-genai SDK."""
        client = self._get_client()
        contents = self._build_contents(request)
        config = types.GenerateContentConfig(
            system_instruction=(
                "You are SenseConnect's concise voice accessibility assistant. "
                f"Respond clearly in 1-3 short sentences in language={request.language}."
            ),
            temperature=0.3,
        )
        candidates = self._candidate_models()
        tried: List[str] = []
        last_404_error: Optional[genai_errors.APIError] = None

        for candidate in candidates:
            tried.append(candidate)
            try:
                stream = client.models.generate_content_stream(
                    model=candidate,
                    contents=contents,
                    config=config,
                )
                chunks: List[str] = []
                for chunk in stream:
                    text = getattr(chunk, "text", None)
                    if text:
                        chunks.append(text)
                self.active_model = candidate
                for text in chunks:
                    yield text
                return
            except genai_errors.APIError as exc:
                if getattr(exc, "code", None) == 404:
                    last_404_error = exc
                    logger.warning(
                        "upstream_stream_model_404 model=%s detail=%s",
                        candidate,
                        sanitize_diagnostic(getattr(exc, "message", None) or str(exc)),
                    )
                    continue
                self._raise_for_api_error(exc, candidate)

        if last_404_error is not None:
            self._raise_for_api_error(last_404_error, tried[-1] if tried else self.active_model)

    def _validate_and_normalize(self, raw_json: str, model_used: Optional[str] = None) -> ChatResponse:
        try:
            parsed = GeminiStructuredOutput.model_validate(json.loads(raw_json))
        except Exception as exc:
            raise ProxyServiceError(
                status_code=502,
                code="INVALID_MODEL_OUTPUT",
                message="Upstream model returned invalid structured JSON.",
                diagnostic=f"model={model_used or self.active_model}",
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
            model=model_used or self.active_model,
        )
