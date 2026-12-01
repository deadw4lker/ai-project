"""WebSocket streaming tests for /ws/analyze."""

from __future__ import annotations

import io
import wave

import numpy as np
from fastapi.testclient import TestClient

from app.main import create_app
from app.model import Wav2Vec2AasistDetector


def _make_wav_bytes(duration_s: float = 3.0, sample_rate: int = 16000) -> bytes:
    t = np.linspace(0, duration_s, int(sample_rate * duration_s), endpoint=False)
    sine = 0.4 * np.sin(2 * np.pi * 300.0 * t).astype(np.float32)
    pcm = (np.clip(sine, -1.0, 1.0) * 32767.0).astype(np.int16)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm.tobytes())
    return buf.getvalue()


def test_ws_analyze_streams_3s_wav_windows() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    wav_bytes = _make_wav_bytes(3.0)

    with client.websocket_connect("/ws/analyze") as ws:
        ws.send_bytes(wav_bytes)
        payload = ws.receive_json()
        assert 0.0 <= payload["ai_probability"] <= 0.99
        assert payload["risk_level"] in {"LOW", "MEDIUM", "HIGH"}
        assert payload["duration_seconds"] == 3.0
        assert "100%" not in payload["confidence_label"]

        ws.send_bytes(b"invalid-wav")
        err_payload = ws.receive_json()
        assert "error" in err_payload
