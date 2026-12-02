"""Spectra-AASIST3 anti-spoofing detector (ONNX Runtime, CPU).

Spectra-AASIST3 pairs an XLS-R-300M wav2vec2 front-end with a KAN-enhanced
AASIST back-end. It is the official clovaai/AASIST lineage, retrained and
benchmarked on ASVspoof 2019/2021, In-the-Wild, CD-ADD and related sets
(higher logit = bona fide).

Checkpoint: https://huggingface.co/lab260/Spectra-AASIST3 (Apache-2.0).
The ONNX export takes a raw float32 [batch, 64600] waveform window and returns
2-class logits. Preprocessing (0.97 preemphasis over the full waveform, then a
deterministic first-64,600-sample window, tiled if shorter) mirrors the model's
reference wrapper.
"""

from __future__ import annotations

import os
import threading
from pathlib import Path

import numpy as np
from scipy.signal import resample_poly

from app.model import DeepfakeDetector, InferenceResult

WINDOW_SAMPLES = 64600
PREEMPHASIS_COEFF = 0.97
SAMPLE_RATE_HZ = 16000
MODEL_NAME = "Spectra-AASIST3 (XLS-R-300M + KAN-AASIST, ONNX)"
MODE = "spectra_aasist3_onnx"
DEFAULT_MODEL_PATH = Path(__file__).resolve().parent.parent / "models" / "spectra-aasist3.onnx"


class SpectraAasistOnnxDetector(DeepfakeDetector):
    """Runs the Spectra-AASIST3 ONNX checkpoint on CPU with bounded probabilities."""

    model_name = MODEL_NAME
    mode = MODE
    sample_rate_hz = SAMPLE_RATE_HZ
    window_samples = WINDOW_SAMPLES

    def __init__(
        self,
        model_path: str | Path | None = None,
        intra_op_threads: int | None = None,
    ) -> None:
        env_path = os.getenv("VOICEGUARD_SPECTRA_ONNX")
        self.model_path = Path(model_path or env_path or DEFAULT_MODEL_PATH)
        env_threads = int(os.getenv("VOICEGUARD_ONNX_THREADS", "0") or 0)
        self.intra_op_threads = intra_op_threads or env_threads or (os.cpu_count() or 4)
        self._session = None
        self._lock = threading.Lock()

    @property
    def loaded(self) -> bool:
        return self._session is not None

    def load(self) -> None:
        if self._session is not None:
            return
        if not self.model_path.exists():
            raise FileNotFoundError(f"Spectra-AASIST3 ONNX model not found: {self.model_path}")

        import onnxruntime as ort

        options = ort.SessionOptions()
        options.intra_op_num_threads = self.intra_op_threads
        options.inter_op_num_threads = 1
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
        options.log_severity_level = 3
        session = ort.InferenceSession(
            str(self.model_path),
            sess_options=options,
            providers=["CPUExecutionProvider"],
        )
        # Warm up once so the first real request does not pay lazy-init cost.
        session.run(["logits"], {"wav": np.zeros((1, WINDOW_SAMPLES), dtype=np.float32)})
        self._session = session

    def predict(self, samples: np.ndarray, sample_rate: int) -> InferenceResult:
        if self._session is None:
            self.load()

        waveform = self._prepare(samples, sample_rate)
        with self._lock:
            logits = self._session.run(["logits"], {"wav": waveform[None, :]})[0][0]

        logits = np.asarray(logits, dtype=np.float64)
        shifted = np.exp(logits - np.max(logits))
        probabilities = shifted / np.sum(shifted)
        # Class 0 = spoof, class 1 = bona fide (per the checkpoint's reference wrapper).
        ai_probability = float(np.clip(probabilities[0], 0.01, 0.99))
        return InferenceResult(
            ai_probability=round(ai_probability, 4),
            model_name=MODEL_NAME,
            mode=MODE,
        )

    @staticmethod
    def _prepare(samples: np.ndarray, sample_rate: int) -> np.ndarray:
        audio = np.asarray(samples, dtype=np.float32).reshape(-1)
        if audio.size == 0:
            raise ValueError("Audio contains zero samples")

        if sample_rate != SAMPLE_RATE_HZ:
            gcd = int(np.gcd(sample_rate, SAMPLE_RATE_HZ))
            audio = resample_poly(audio, SAMPLE_RATE_HZ // gcd, sample_rate // gcd).astype(np.float32)

        emphasized = audio.copy()
        emphasized[1:] = audio[1:] - PREEMPHASIS_COEFF * audio[:-1]

        if emphasized.size >= WINDOW_SAMPLES:
            return emphasized[:WINDOW_SAMPLES].astype(np.float32)
        repeats = WINDOW_SAMPLES // emphasized.size + 1
        return np.tile(emphasized, repeats)[:WINDOW_SAMPLES].astype(np.float32)
