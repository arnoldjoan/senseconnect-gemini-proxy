import asyncio
import time
from typing import Iterator, List

import httpx
import pytest

from app import main as main_module
from app.gemini_service import GeminiService, ProxyServiceError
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
        super().__init__(api_key="test-secret-do-not-leak" if configured else "", model="gemini-2.5-flash")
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


def test_health_configured_and_never_leaks_secret():
    service = FakeGeminiService(configured=True)
    res = _request(service, "GET", "/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["apiKeyConfigured"] is True
    assert body["model"] == "gemini-2.5-flash"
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
        model="gemini-2.5-flash",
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
    service = GeminiService(api_key="", model="gemini-2.5-flash")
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
        error=ProxyServiceError(429, "QUOTA_EXCEEDED", "Gemini quota exceeded.")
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
        model="gemini-2.5-flash",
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
