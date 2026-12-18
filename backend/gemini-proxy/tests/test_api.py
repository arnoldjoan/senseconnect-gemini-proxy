import asyncio
import time
from types import SimpleNamespace
from typing import Iterator, List

import httpx
import pytest
from google.genai import errors as genai_errors

from app import main as main_module
from app.gemini_service import (
    DEFAULT_GEMINI_MODEL,
    GeminiService,
    ProxyServiceError,
    normalize_model_id,
    sanitize_diagnostic,
)
from app.main import app, get_gemini_service, get_rate_limiter
from app.rate_limit import SlidingWindowRateLimiter
from app.schemas import AllowedAction, ChatRequest, ChatResponse


class FakeGeminiService(GeminiService):
    def __init__(
        self,
        configured: bool = True,
        response: ChatResponse | None = None,
        error: ProxyServiceError | None = None,
        delay_seconds: float = 0.0,
        stream_chunks: List[str] | None = None,
    ) -> None:
        super().__init__(
            api_key="test-secret-do-not-leak" if configured else "",
            model=DEFAULT_GEMINI_MODEL,
        )
        self._configured = configured
        self._response = response
        self._error = error
        self._delay_seconds = delay_seconds
        self._stream_chunks = stream_chunks or ["Hello ", "from ", "SenseConnect."]
        self.received_requests: List[ChatRequest] = []

    def is_configured(self) -> bool:
        return self._configured

    def generate_chat(self, request: ChatRequest) -> ChatResponse:
        self.received_requests.append(request)
        if self._delay_seconds > 0:
            time.sleep(self._delay_seconds)
        if not self._configured:
            raise ProxyServiceError(503, "API_KEY_MISSING", "GEMINI_API_KEY is not configured.")
        if self._error is not None:
            raise self._error
        assert self._response is not None
        return self._response

    def stream_chat(self, request: ChatRequest) -> Iterator[str]:
        self.received_requests.append(request)
        for chunk in self._stream_chunks:
            yield chunk


class StubModelsApi:
    """Mocks google-genai client.models for 404 fallback and models.list() discovery tests."""

    def __init__(self, responses_by_model: dict, listed_models: list | None = None) -> None:
        self._responses = responses_by_model
        self._listed_models = listed_models or []
        self.attempted_models: List[str] = []

    def generate_content(self, model: str, contents, config):
        self.attempted_models.append(model)
        outcome = self._responses.get(model)
        if isinstance(outcome, Exception):
            raise outcome
        if outcome is None:
            raise genai_errors.APIError(
                404,
                {"error": {"code": 404, "message": f"models/{model} is not found", "status": "NOT_FOUND"}},
            )
        return SimpleNamespace(text=outcome)

    def list(self):
        return iter(self._listed_models)


@pytest.fixture(autouse=True)
def reset_overrides():
    app.dependency_overrides.clear()
    yield
    app.dependency_overrides.clear()


def _request(service: GeminiService, method: str, path: str, rate_limit: int = 30, **kwargs) -> httpx.Response:
    limiter = SlidingWindowRateLimiter(max_requests=rate_limit, window_seconds=60)
    app.dependency_overrides[get_gemini_service] = lambda: service
    app.dependency_overrides[get_rate_limiter] = lambda: limiter

    async def _run() -> httpx.Response:
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="https://test.senseconnect") as client:
            return await client.request(method, path, **kwargs)

    return asyncio.run(_run())


def test_model_id_normalization_and_default():
    assert DEFAULT_GEMINI_MODEL == "gemini-3.8-flash"
    assert normalize_model_id("models/gemini-3.8-flash") == "gemini-3.8-flash"
    assert normalize_model_id("  gemini-3.5-flash-lite  ") == "gemini-3.5-flash-lite"
    assert normalize_model_id("") == DEFAULT_GEMINI_MODEL
    assert normalize_model_id(None) == DEFAULT_GEMINI_MODEL


def test_sanitize_diagnostic_redacts_api_keys_and_tokens():
    leaked = (
        "Error calling https://generativelanguage.googleapis.com/v1beta?key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz1234 "
        "with Authorization Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig"
    )
    safe = sanitize_diagnostic(leaked)
    assert "AIzaSy" not in safe
    assert "eyJhbGci" not in safe
    assert "[REDACTED]" in safe


def test_404_on_retired_model_recovers_via_fallback_and_caches_active_model():
    valid_json = (
        '{"spokenResponse":"Hello! I am ready to help.",'
        '"action":"NONE","requiresConfirmation":false,"needsClarification":false}'
    )
    stub_models = StubModelsApi(
        responses_by_model={
            "gemini-2.5-flash": genai_errors.APIError(
                404,
                {"error": {"code": 404, "message": "models/gemini-2.5-flash is not found", "status": "NOT_FOUND"}},
            ),
            "gemini-3.8-flash": valid_json,
        }
    )
    service = GeminiService(
        api_key="AIzaSyFakeKeyForUnitTestOnly1234567890",
        model="gemini-2.5-flash",
        fallback_models=["gemini-3.8-flash", "gemini-3.5-flash-lite"],
    )
    service._client = SimpleNamespace(models=stub_models)

    res = service.generate_chat(ChatRequest(message="Hi"))
    assert res.spokenResponse == "Hello! I am ready to help."
    assert res.model == "gemini-3.8-flash"
    assert service.active_model == "gemini-3.8-flash"
    assert stub_models.attempted_models == ["gemini-2.5-flash", "gemini-3.8-flash"]

    # Second call uses cached active_model directly without hitting 404 again
    stub_models.attempted_models.clear()
    service.generate_chat(ChatRequest(message="Again"))
    assert stub_models.attempted_models == ["gemini-3.8-flash"]


def test_404_on_all_static_models_discovers_available_flash_via_models_list():
    valid_json = (
        '{"spokenResponse":"Opening Vision Assist.",'
        '"action":"OPEN_VISION","requiresConfirmation":false,"needsClarification":false}'
    )
    discovered_entry = SimpleNamespace(
        name="models/gemini-3.9-flash",
        supported_actions=["generateContent"],
    )
    stub_models = StubModelsApi(
        responses_by_model={"gemini-3.9-flash": valid_json},
        listed_models=[
            SimpleNamespace(name="models/text-embedding-004", supported_actions=["embedContent"]),
            discovered_entry,
        ],
    )
    service = GeminiService(
        api_key="AIzaSyFakeKeyForUnitTestOnly1234567890",
        model="gemini-2.5-flash",
        fallback_models=["gemini-3.8-flash"],
    )
    service._client = SimpleNamespace(models=stub_models)

    res = service.generate_chat(ChatRequest(message="Open Vision Assist"))
    assert res.action == AllowedAction.OPEN_VISION
    assert res.model == "gemini-3.9-flash"
    assert service.active_model == "gemini-3.9-flash"


def test_404_on_all_models_raises_model_not_found_with_safe_diagnostic():
    stub_models = StubModelsApi(responses_by_model={}, listed_models=[])
    service = GeminiService(
        api_key="AIzaSyFakeKeyForUnitTestOnly1234567890",
        model="gemini-2.5-flash",
        fallback_models=[],
    )
    service._client = SimpleNamespace(models=stub_models)

    with pytest.raises(ProxyServiceError) as exc_info:
        service.generate_chat(ChatRequest(message="Hi"))

    err = exc_info.value
    assert err.status_code == 502
    assert err.code == "UPSTREAM_MODEL_NOT_FOUND"
    assert err.upstream_status == 404
    assert "gemini-2.5-flash" in err.diagnostic
    assert "AIzaSyFakeKey" not in err.diagnostic


def test_health_configured_and_never_leaks_secret():
    service = FakeGeminiService(configured=True)
    res = _request(service, "GET", "/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["apiKeyConfigured"] is True
    assert body["model"] == DEFAULT_GEMINI_MODEL
    assert body["configuredModel"] == DEFAULT_GEMINI_MODEL
    assert "test-secret-do-not-leak" not in res.text


def test_health_degraded_when_api_key_missing():
    service = FakeGeminiService(configured=False)
    res = _request(service, "GET", "/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "degraded"
    assert body["apiKeyConfigured"] is False


def test_chat_success_preserves_context_and_structured_action():
    expected = ChatResponse(
        spokenResponse="Opening Vision Assist to read your document.",
        action=AllowedAction.VISION_READ_DOCUMENT,
        parameters={},
        requiresConfirmation=False,
        needsClarification=False,
        model=DEFAULT_GEMINI_MODEL,
    )
    service = FakeGeminiService(response=expected)

    res = _request(
        service,
        "POST",
        "/chat",
        json={
            "message": "Read this document",
            "language": "te",
            "userRole": "primary_user",
            "history": [{"role": "user", "text": "Hi"}, {"role": "model", "text": "Hello!"}],
        },
        headers={"Authorization": "Bearer fake-firebase-token"},
    )
    assert res.status_code == 200
    data = res.json()
    assert data["action"] == "VISION_READ_DOCUMENT"
    assert data["spokenResponse"] == "Opening Vision Assist to read your document."
    assert len(service.received_requests) == 1
    assert len(service.received_requests[0].history) == 2
    assert service.received_requests[0].language == "te"


def test_sensitive_actions_force_confirmation_in_normalization():
    service = GeminiService(api_key="", model=DEFAULT_GEMINI_MODEL)
    for action_name in (
        "PREPARE_SOS",
        "SEND_EMERGENCY_MESSAGE",
        "MANAGE_EMERGENCY_CONTACTS",
        "CHANGE_ACCOUNT_ROLE",
    ):
        raw = (
            '{"spokenResponse":"Please confirm.",'
            f'"action":"{action_name}",'
            '"requiresConfirmation":false,'
            '"needsClarification":false}'
        )
        normalized = service._validate_and_normalize(raw)
        assert normalized.requiresConfirmation is True


def test_chat_rejects_blank_message_with_422():
    service = FakeGeminiService(configured=True)
    res = _request(service, "POST", "/chat", json={"message": "   ", "language": "en"})
    assert res.status_code == 422


def test_chat_returns_503_when_api_key_missing():
    service = FakeGeminiService(configured=False)
    res = _request(service, "POST", "/chat", json={"message": "Hello"})
    assert res.status_code == 503


def test_chat_maps_upstream_quota_error_to_429():
    service = FakeGeminiService(
        error=ProxyServiceError(429, "QUOTA_EXCEEDED", "Gemini quota exceeded.", upstream_status=429)
    )
    res = _request(service, "POST", "/chat", json={"message": "Open Vision Assist"})
    assert res.status_code == 429


def test_chat_timeout_returns_504(monkeypatch):
    monkeypatch.setattr(main_module, "REQUEST_TIMEOUT_SECONDS", 0.05)
    service = FakeGeminiService(
        response=ChatResponse(spokenResponse="Late", action=AllowedAction.NONE),
        delay_seconds=0.25,
    )
    res = _request(service, "POST", "/chat", json={"message": "Slow request"})
    assert res.status_code == 504


def test_chat_rate_limiting_returns_429_with_retry_after():
    expected = ChatResponse(
        spokenResponse="Ready.",
        action=AllowedAction.NONE,
        model=DEFAULT_GEMINI_MODEL,
    )
    service = FakeGeminiService(response=expected)
    limiter = SlidingWindowRateLimiter(max_requests=2, window_seconds=60)
    app.dependency_overrides[get_gemini_service] = lambda: service
    app.dependency_overrides[get_rate_limiter] = lambda: limiter

    async def _run_three():
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="https://test.senseconnect") as client:
            r1 = await client.post("/chat", json={"message": "One"})
            r2 = await client.post("/chat", json={"message": "Two"})
            r3 = await client.post("/chat", json={"message": "Three"})
            return r1, r2, r3

    r1, r2, r3 = asyncio.run(_run_three())
    assert r1.status_code == 200
    assert r2.status_code == 200
    assert r3.status_code == 429
    assert "retry-after" in {k.lower() for k in r3.headers.keys()}


def test_chat_stream_returns_sse_chunks():
    service = FakeGeminiService(configured=True, stream_chunks=["Opening ", "Obstacle Assist."])
    res = _request(service, "POST", "/chat/stream", json={"message": "Help me walk safely"})
    assert res.status_code == 200
    assert "text/event-stream" in res.headers["content-type"]
    assert "Opening " in res.text
    assert "Obstacle Assist." in res.text
    assert "[DONE]" in res.text
