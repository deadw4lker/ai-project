"""Deepfake voice classifier abstraction (wav2vec2/AASIST-style + placeholder fallback)."""

from __future__ import annotations

import logging
import os
from abc import ABC, abstractmethod
from dataclasses import dataclass

import numpy as np

logger = logging.getLogger("voiceguard.model")


@dataclass(frozen=True)
class InferenceResult:
    """Deepfake inference output bounded strictly below 100% certainty."""

    ai_probability: float
    model_name: str
    mode: str


class DeepfakeDetector(ABC):
    """Interface for deepfake audio detectors (swappable for TFLite/ONNX/HF)."""

    @abstractmethod
    def predict(self, samples: np.ndarray, sample_rate: int) -> InferenceResult:
        """Return bounded AI voice probability in [0.01, 0.99]."""


class Wav2Vec2AasistDetector(DeepfakeDetector):
    """
    ASVspoof-trained wav2vec2/AASIST-style classifier via Hugging Face Transformers.

    When `use_hf=False` (default for offline/fast startup) or if weights cannot be
    loaded, falls back cleanly to a deterministic acoustic-feature heuristic so the
    end-to-end pipeline remains testable without downloading large checkpoints.
    """

    def __init__(
        self,
        model_id: str | None = None,
        use_hf: bool | None = None,
    ) -> None:
        self.model_id = model_id or os.getenv(
            "VOICEGUARD_HF_MODEL",
            "Gustking/wav2vec2-large-xlsr-deepfake-audio-classification",
        )
        if use_hf is None:
            env_val = os.getenv("VOICEGUARD_USE_HF", "false").strip().lower()
            self.use_hf = env_val in {"1", "true", "yes"}
        else:
            self.use_hf = use_hf

        self._pipeline = None
        if self.use_hf:
            self._try_load_hf_pipeline()

    def _try_load_hf_pipeline(self) -> None:
        try:
            from transformers import pipeline

            logger.info("Loading Hugging Face audio-classification model: %s", self.model_id)
            self._pipeline = pipeline(
                task="audio-classification",
                model=self.model_id,
            )
            logger.info("Loaded Hugging Face model successfully.")
        except Exception as exc:  # noqa: BLE001 - graceful fallback when offline
            logger.warning(
                "Could not load Hugging Face model '%s' (%s). Falling back to acoustic placeholder.",
                self.model_id,
                exc,
            )
            self._pipeline = None

    def predict(self, samples: np.ndarray, sample_rate: int) -> InferenceResult:
        if self._pipeline is not None:
            prob = self._predict_hf(samples, sample_rate)
            return InferenceResult(
                ai_probability=prob,
                model_name=self.model_id,
                mode="huggingface_wav2vec2",
            )

        prob = self._predict_acoustic_placeholder(samples, sample_rate)
        return InferenceResult(
            ai_probability=prob,
            model_name=f"{self.model_id} (placeholder)",
            mode="acoustic_placeholder",
        )

    def _predict_hf(self, samples: np.ndarray, sample_rate: int) -> float:
        results = self._pipeline({"raw": samples, "sampling_rate": sample_rate})
        ai_score = 0.5
        for item in results:
            label = str(item.get("label", "")).lower()
            score = float(item.get("score", 0.0))
            if any(tok in label for tok in ("fake", "spoof", "ai", "synthetic", "1")):
                ai_score = score
                break
            if any(tok in label for tok in ("real", "bonafide", "human", "0")):
                ai_score = 1.0 - score
                break
        return float(np.clip(ai_score, 0.01, 0.99))

    @staticmethod
    def _predict_acoustic_placeholder(samples: np.ndarray, sample_rate: int) -> float:
        """
        Lightweight spectral/temporal heuristic placeholder for wav2vec2/AASIST.

        Inspects spectral flatness, zero-crossing stability, and energy modulation
        to produce a reproducible probability in [0.05, 0.92] without claiming 100%.
        """
        rms = float(np.sqrt(np.mean(samples ** 2))) if len(samples) else 0.0
        if rms < 1e-4:
            # Near-silence should stay low-risk rather than alarming the user.
            return 0.08

        # Frame-level analysis (25 ms frames)
        frame_len = max(160, int(sample_rate * 0.025))
        n_frames = max(1, len(samples) // frame_len)
        trimmed = samples[: n_frames * frame_len].reshape(n_frames, frame_len)

        # Zero-crossing rate variance across frames
        signs = np.signbit(trimmed)
        zcr = np.mean(signs[:, 1:] != signs[:, :-1], axis=1)
        zcr_std = float(np.std(zcr)) if len(zcr) > 1 else 0.0

        # Spectral flatness on Hann-windowed magnitude spectrum
        window = np.hanning(frame_len).astype(np.float32)
        spectrum = np.abs(np.fft.rfft(trimmed * window, axis=1)) + 1e-9
        geo_mean = np.exp(np.mean(np.log(spectrum), axis=1))
        arith_mean = np.mean(spectrum, axis=1)
        flatness = float(np.mean(geo_mean / arith_mean))

        # High-frequency energy ratio (> 4 kHz)
        freqs = np.fft.rfftfreq(frame_len, d=1.0 / sample_rate)
        hf_mask = freqs >= 4000.0
        hf_ratio = float(
            np.mean(spectrum[:, hf_mask]) / np.mean(spectrum)
        ) if np.any(hf_mask) else 0.0

        # Combine into a smooth bounded score [0.05, 0.92]
        raw = 0.25 + 0.45 * flatness + 0.20 * max(0.0, 0.12 - zcr_std) * 4.0 + 0.10 * min(1.0, hf_ratio)
        return round(float(np.clip(raw, 0.05, 0.92)), 4)
