"""FastAPI entrypoint for VoiceGuard deepfake voice, WebSocket streaming, phishing URL, and hashed caller reputation."""

from __future__ import annotations

import asyncio
import time
from collections import defaultdict, deque

from fastapi import FastAPI, File, HTTPException, Request, UploadFile, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, Field

from app.audio import decode_wav_bytes
from app.detector_factory import build_default_detector
from app.model import DeepfakeDetector
from app.reputation import CallerReputationStore
from app.url_analyzer import UnsafeUrlError, inspect_url_safely

DISCLAIMER_TEXT = (
    "Results are probabilistic estimates and can be inaccurate due to background noise, "
    "compression, or phone speaker distortion. Never treat this as 100% proof."
)
MAX_AUDIO_UPLOAD_BYTES = 10 * 1024 * 1024  # 10 MB guard
RATE_LIMIT_PER_MINUTE = 30


class AnalyzeResponse(BaseModel):
    ai_probability: float = Field(..., ge=0.0, le=0.99)
    risk_level: str
    confidence_label: str
    disclaimer: str
    model_name: str
    mode: str
    duration_seconds: float


class AnalyzeUrlRequest(BaseModel):
    url: str = Field(..., min_length=4, max_length=2048)
    text: str = Field(default="", max_length=4000)
    sender_hash: str | None = Field(default=None, max_length=128)


class AnalyzeUrlResponse(BaseModel):
    original_url: str
    expanded_url: str
    redirect_count: int
    safe_browsing_threat: str | None
    ssl_valid: bool | None
    domain_age_days: int | None
    risk_score: float = Field(..., ge=0.0, le=0.99)
    reasons: list[str]
    advisory_explanation: str | None = None


class CheckCallerHashRequest(BaseModel):
    number_hash: str = Field(..., pattern=r"^[a-fA-F0-9]{64}$")


class CheckCallerHashResponse(BaseModel):
    reported: bool
    reputation_score: float = Field(..., ge=0.0, le=0.99)
    report_count: int


def classify_risk(ai_probability: float) -> tuple[str, str]:
    pct = int(round(ai_probability * 100))
    pct = min(pct, 99)
    if ai_probability >= 0.65:
        return "HIGH", f"Likely AI voice ({pct}%)"
    if ai_probability >= 0.35:
        return "MEDIUM", f"Uncertain / possible synthetic audio ({pct}%)"
    return "LOW", f"Likely human voice ({pct}% AI)"


def create_app(
    detector: DeepfakeDetector | None = None,
    reputation_store: CallerReputationStore | None = None,
) -> FastAPI:
    app = FastAPI(
        title="VoiceGuard Inference API",
        description="Deepfake voice (HTTP + WebSocket), phishing URL, and hashed caller reputation backend.",
        version="0.5.0",
    )
    active_detector = detector or build_default_detector()
    active_reputation = reputation_store or CallerReputationStore()
    rate_buckets: dict[str, deque[float]] = defaultdict(deque)

    def enforce_rate_limit(client_ip: str) -> None:
        now = time.monotonic()
        bucket = rate_buckets[client_ip]
        while bucket and now - bucket[0] > 60.0:
            bucket.popleft()
        if len(bucket) >= RATE_LIMIT_PER_MINUTE:
            raise HTTPException(status_code=429, detail="Rate limit exceeded. Try again shortly.")
        bucket.append(now)

    def _run_audio_inference(raw_bytes: bytes) -> AnalyzeResponse:
        if len(raw_bytes) > MAX_AUDIO_UPLOAD_BYTES:
            raise ValueError("Audio upload exceeds 10 MB limit.")
        decoded = decode_wav_bytes(raw_bytes)
        result = active_detector.predict(decoded.samples, decoded.sample_rate)
        risk_level, label = classify_risk(result.ai_probability)
        return AnalyzeResponse(
            ai_probability=result.ai_probability,
            risk_level=risk_level,
            confidence_label=label,
            disclaimer=DISCLAIMER_TEXT,
            model_name=result.model_name,
            mode=result.mode,
            duration_seconds=round(decoded.duration_seconds, 3),
        )

    @app.get("/health")
    def health() -> dict[str, str]:
        model_name = (
            getattr(active_detector, "model_name", None)
            or getattr(active_detector, "model_id", None)
            or "custom"
        )
        mode = getattr(active_detector, "mode", None)
        if not mode:
            mode = (
                "huggingface_wav2vec2"
                if getattr(active_detector, "_pipeline", None)
                else "acoustic_placeholder"
            )
        return {"status": "ok", "model": model_name, "mode": mode}

    @app.post("/analyze", response_model=AnalyzeResponse)
    async def analyze_audio(file: UploadFile = File(...)) -> AnalyzeResponse:
        raw_bytes = await file.read()
        if len(raw_bytes) > MAX_AUDIO_UPLOAD_BYTES:
            raise HTTPException(status_code=413, detail="Audio upload exceeds 10 MB limit.")
        try:
            return await asyncio.to_thread(_run_audio_inference, raw_bytes)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @app.websocket("/ws/analyze")
    async def analyze_audio_ws(websocket: WebSocket) -> None:
        await websocket.accept()
        try:
            while True:
                raw_bytes = await websocket.receive_bytes()
                try:
                    response = await asyncio.to_thread(_run_audio_inference, raw_bytes)
                    await websocket.send_json(response.model_dump())
                except ValueError as exc:
                    await websocket.send_json({"error": str(exc)})
        except WebSocketDisconnect:
            return

    @app.post("/analyze-url", response_model=AnalyzeUrlResponse)
    def analyze_url(payload: AnalyzeUrlRequest, request: Request) -> AnalyzeUrlResponse:
        client_ip = request.client.host if request.client else "unknown"
        enforce_rate_limit(client_ip)
        try:
            res = inspect_url_safely(payload.url, message_text=payload.text)
        except UnsafeUrlError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

        return AnalyzeUrlResponse(
            original_url=res.original_url,
            expanded_url=res.expanded_url,
            redirect_count=res.redirect_count,
            safe_browsing_threat=res.safe_browsing_threat,
            ssl_valid=res.ssl_valid,
            domain_age_days=res.domain_age_days,
            risk_score=res.risk_score,
            reasons=res.reasons,
            advisory_explanation=res.advisory_explanation,
        )

    @app.post("/check-caller-hash", response_model=CheckCallerHashResponse)
    def check_caller_hash(
        payload: CheckCallerHashRequest,
        request: Request,
    ) -> CheckCallerHashResponse:
        client_ip = request.client.host if request.client else "unknown"
        enforce_rate_limit(client_ip)
        match = active_reputation.lookup(payload.number_hash)
        return CheckCallerHashResponse(
            reported=match.reported,
            reputation_score=match.reputation_score,
            report_count=match.report_count,
        )

    return app


app = create_app()
