"""FastAPI entrypoint for VoiceGuard deepfake voice inference."""

from __future__ import annotations

from fastapi import FastAPI, File, HTTPException, UploadFile
from pydantic import BaseModel, Field

from app.audio import decode_wav_bytes
from app.model import DeepfakeDetector, Wav2Vec2AasistDetector

DISCLAIMER_TEXT = (
    "Results are probabilistic estimates and can be inaccurate due to background noise, "
    "compression, or phone speaker distortion. Never treat this as 100% proof."
)


class AnalyzeResponse(BaseModel):
    ai_probability: float = Field(..., ge=0.0, le=0.99)
    risk_level: str
    confidence_label: str
    disclaimer: str
    model_name: str
    mode: str
    duration_seconds: float


def classify_risk(ai_probability: float) -> tuple[str, str]:
    pct = int(round(ai_probability * 100))
    pct = min(pct, 99)
    if ai_probability >= 0.65:
        return "HIGH", f"Likely AI voice ({pct}%)"
    if ai_probability >= 0.35:
        return "MEDIUM", f"Uncertain / possible synthetic audio ({pct}%)"
    return "LOW", f"Likely human voice ({pct}% AI)"


def create_app(detector: DeepfakeDetector | None = None) -> FastAPI:
    app = FastAPI(
        title="VoiceGuard Inference API",
        description="Deepfake voice detection backend for the VoiceGuard Android app.",
        version="0.1.0",
    )
    active_detector = detector or Wav2Vec2AasistDetector()

    @app.get("/health")
    def health() -> dict[str, str]:
        model_name = getattr(active_detector, "model_id", "custom")
        mode = "huggingface_wav2vec2" if getattr(active_detector, "_pipeline", None) else "acoustic_placeholder"
        return {"status": "ok", "model": model_name, "mode": mode}

    @app.post("/analyze", response_model=AnalyzeResponse)
    async def analyze_audio(file: UploadFile = File(...)) -> AnalyzeResponse:
        raw_bytes = await file.read()
        try:
            decoded = decode_wav_bytes(raw_bytes)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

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

    return app


app = create_app()
