"""Selects and loads the deepfake voice detector from environment configuration.

VOICEGUARD_DETECTOR:
  spectra  (default) - Spectra-AASIST3 ONNX checkpoint (XLS-R-300M + KAN-AASIST)
  hf                 - Hugging Face wav2vec2 audio-classification pipeline
  acoustic           - deterministic acoustic-feature placeholder (no ML)
"""

from __future__ import annotations

import logging
import os

from app.model import DeepfakeDetector, Wav2Vec2AasistDetector
from app.spectra_detector import SpectraAasistOnnxDetector

logger = logging.getLogger("voiceguard.detector")


def build_default_detector() -> DeepfakeDetector:
    choice = os.getenv("VOICEGUARD_DETECTOR", "spectra").strip().lower()

    if choice in {"acoustic", "placeholder", "heuristic"}:
        logger.info("Using acoustic placeholder detector (VOICEGUARD_DETECTOR=%s).", choice)
        return Wav2Vec2AasistDetector(use_hf=False)

    if choice in {"hf", "wav2vec2", "huggingface"}:
        logger.info("Using Hugging Face wav2vec2 detector (VOICEGUARD_DETECTOR=%s).", choice)
        return Wav2Vec2AasistDetector(use_hf=True)

    detector = SpectraAasistOnnxDetector()
    try:
        detector.load()
        logger.info("Loaded Spectra-AASIST3 ONNX detector from %s", detector.model_path)
        return detector
    except Exception:  # noqa: BLE001 - keep the API up with an honest fallback
        logger.exception(
            "Spectra-AASIST3 detector unavailable at %s. "
            "Falling back to acoustic placeholder.",
            detector.model_path,
        )
        return Wav2Vec2AasistDetector(use_hf=False)
