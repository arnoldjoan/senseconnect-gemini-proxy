import asyncio
import hashlib
import json
import logging
import os
import time
import uuid
from typing import AsyncIterator

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, StreamingResponse

from .gemini_service import GeminiService, ProxyServiceError
from .rate_limit import SlidingWindowRateLimiter
from .schemas import ChatRequest, ChatResponse, HealthResponse

load_dotenv()

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s [senseconnect-proxy] %(message)s",
)
logger = logging.getLogger("senseconnect.proxy")

REQUEST_TIMEOUT_SECONDS = float(os.environ.get("REQUEST_TIMEOUT_SECONDS", "20"))
RATE_LIMIT_PER_MINUTE = int(os.environ.get("RATE_LIMIT_PER_MINUTE", "30"))
ALLOWED_ORIGINS = [
    origin.strip()
    for origin in os.environ.get("ALLOWED_ORIGINS", "*").split(",")
    if origin.strip()
]

_default_service = GeminiService()
_rate_limiter = SlidingWindowRateLimiter(
    max_requests=RATE_LIMIT_PER_MINUTE,
    window_seconds=60,
)


def get_gemini_service() -> GeminiService:
    return _default_service


def get_rate_limiter() -> SlidingWindowRateLimiter:
    return _rate_limiter


def _client_key(request: Request) -> str:
    """Derives an anonymized rate-limit key without logging tokens or secrets."""
    auth_header = request.headers.get("authorization", "")
    if auth_header.lower().startswith("bearer ") and len(auth_header) > 12:
        digest = hashlib.sha256(auth_header.encode("utf-8")).hexdigest()[:16]
        return f"tok:{digest}"
    forwarded = request.headers.get("x-forwarded-for", "")
    if forwarded:
        return f"ip:{forwarded.split(',')[0].strip()}"
    host = request.client.host if request.client else "unknown"
    return f"ip:{host}"


app = FastAPI(
    title="SenseConnect Secure Gemini Proxy",
    version="1.0.0",
    description="Backend proxy keeping GEMINI_API_KEY strictly server-side for the SenseConnect Android app.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=ALLOWED_ORIGINS or ["*"],
    allow_credentials=False,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["Content-Type", "Authorization", "Accept"],
)


@app.get("/health", response_model=HealthResponse)
async def health_check(
    service: GeminiService = Depends(get_gemini_service),
) -> HealthResponse:
    configured = service.is_configured()
    return HealthResponse(
        status="ok" if configured else "degraded",
        service="senseconnect-gemini-proxy",
        model=service.active_model,
        configuredModel=service.configured_model,
        apiKeyConfigured=configured,
    )


async def _handle_chat(
    payload: ChatRequest,
    request: Request,
    service: GeminiService,
    limiter: SlidingWindowRateLimiter,
) -> ChatResponse:
    req_id = uuid.uuid4().hex[:8]
    start = time.monotonic()

    allowed, retry_after = limiter.check(_client_key(request))
    if not allowed:
        logger.warning("req=%s status=429 rate_limited retry_after=%ds", req_id, retry_after)
        raise HTTPException(
            status_code=429,
            detail="Too many requests. Please wait a moment and try again.",
            headers={"Retry-After": str(retry_after)},
        )

    try:
        result = await asyncio.wait_for(
            asyncio.to_thread(service.generate_chat, payload),
            timeout=REQUEST_TIMEOUT_SECONDS,
        )
    except asyncio.TimeoutError as exc:
        elapsed_ms = int((time.monotonic() - start) * 1000)
        logger.error("req=%s status=504 timeout elapsed_ms=%d", req_id, elapsed_ms)
        raise HTTPException(
            status_code=504,
            detail="Upstream AI service timed out. Please try again.",
        ) from exc
    except ProxyServiceError as exc:
        elapsed_ms = int((time.monotonic() - start) * 1000)
        logger.warning(
            "req=%s status=%d code=%s upstream_status=%s elapsed_ms=%d diagnostic=%s",
            req_id,
            exc.status_code,
            exc.code,
            exc.upstream_status,
            elapsed_ms,
            exc.diagnostic,
        )
        raise HTTPException(status_code=exc.status_code, detail=exc.message) from exc

    elapsed_ms = int((time.monotonic() - start) * 1000)
    # Safe structured log: never logs API key, bearer token, or private user utterance text.
    logger.info(
        "req=%s status=200 model=%s lang=%s role=%s action=%s confirm=%s elapsed_ms=%d",
        req_id,
        result.model,
        payload.language,
        payload.userRole,
        result.action.value,
        result.requiresConfirmation,
        elapsed_ms,
    )
    return result


@app.post("/chat", response_model=ChatResponse)
async def chat_endpoint(
    payload: ChatRequest,
    request: Request,
    service: GeminiService = Depends(get_gemini_service),
    limiter: SlidingWindowRateLimiter = Depends(get_rate_limiter),
) -> ChatResponse:
    return await _handle_chat(payload, request, service, limiter)


@app.post("/api/assistant", response_model=ChatResponse, include_in_schema=False)
async def assistant_alias_endpoint(
    payload: ChatRequest,
    request: Request,
    service: GeminiService = Depends(get_gemini_service),
    limiter: SlidingWindowRateLimiter = Depends(get_rate_limiter),
) -> ChatResponse:
    return await _handle_chat(payload, request, service, limiter)


@app.post("/chat/stream")
async def chat_stream_endpoint(
    payload: ChatRequest,
    request: Request,
    service: GeminiService = Depends(get_gemini_service),
    limiter: SlidingWindowRateLimiter = Depends(get_rate_limiter),
):
    allowed, retry_after = limiter.check(_client_key(request))
    if not allowed:
        return JSONResponse(
            status_code=429,
            content={"detail": "Too many requests. Please wait a moment."},
            headers={"Retry-After": str(retry_after)},
        )

    if not service.is_configured():
        raise HTTPException(
            status_code=503,
            detail="GEMINI_API_KEY is not configured on the backend server.",
        )

    async def event_stream() -> AsyncIterator[str]:
        try:
            chunks = await asyncio.wait_for(
                asyncio.to_thread(lambda: list(service.stream_chat(payload))),
                timeout=REQUEST_TIMEOUT_SECONDS,
            )
            for chunk in chunks:
                yield f"data: {json.dumps({'delta': chunk})}\n\n"
            yield "data: [DONE]\n\n"
        except asyncio.TimeoutError:
            yield f"data: {json.dumps({'error': 'Request timed out'})}\n\n"
        except ProxyServiceError as exc:
            yield f"data: {json.dumps({'error': exc.message})}\n\n"

    return StreamingResponse(event_stream(), media_type="text/event-stream")
