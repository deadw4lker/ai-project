"""Unit and API tests for the VoiceGuard FastAPI backend."""

from __future__ import annotations

import io
import wave

import numpy as np
from fastapi.testclient import TestClient

from app.main import classify_risk, create_app
from app.model import Wav2Vec2AasistDetector


def _make_wav_bytes(samples: np.ndarray, sample_rate: int = 16000) -> bytes:
    pcm = (np.clip(samples, -1.0, 1.0) * 32767.0).astype(np.int16)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm.tobytes())
    return buf.getvalue()


def test_health_endpoint() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    resp = client.get("/health")
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"


def test_analyze_valid_wav_returns_bounded_probability() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    t = np.linspace(0, 1.0, 16000, endpoint=False)
    sine = 0.4 * np.sin(2 * np.pi * 440.0 * t).astype(np.float32)
    wav_bytes = _make_wav_bytes(sine, sample_rate=16000)

    resp = client.post(
        "/analyze",
        files={"file": ("chunk.wav", wav_bytes, "audio/wav")},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert 0.0 <= body["ai_probability"] <= 0.99
    assert body["risk_level"] in {"LOW", "MEDIUM", "HIGH"}
    assert "100%" not in body["confidence_label"]
    assert "disclaimer" in body
    assert body["duration_seconds"] == 1.0


def test_analyze_rejects_invalid_payload() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    resp = client.post(
        "/analyze",
        files={"file": ("bad.wav", b"not-a-wav", "audio/wav")},
    )
    assert resp.status_code == 400


def test_classify_risk_never_claims_100_percent() -> None:
    level, label = classify_risk(0.999)
    assert level == "HIGH"
    assert "99%" in label
    assert "100%" not in label
