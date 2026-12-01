"""Audio loading and preprocessing utilities for VoiceGuard."""

from __future__ import annotations

import io
import wave
from dataclasses import dataclass

import numpy as np
from scipy.signal import resample_poly


TARGET_SAMPLE_RATE = 16000


@dataclass(frozen=True)
class DecodedAudio:
    """Normalized mono float32 waveform and metadata."""

    samples: np.ndarray
    sample_rate: int
    duration_seconds: float


def decode_wav_bytes(data: bytes, target_sr: int = TARGET_SAMPLE_RATE) -> DecodedAudio:
    """Decode WAV bytes into mono float32 samples normalized to [-1.0, 1.0]."""
    if not data:
        raise ValueError("Empty audio payload")

    try:
        with wave.open(io.BytesIO(data), "rb") as wf:
            n_channels = wf.getnchannels()
            sample_width = wf.getsampwidth()
            sample_rate = wf.getframerate()
            n_frames = wf.getnframes()
            raw_frames = wf.readframes(n_frames)
    except wave.Error as exc:
        raise ValueError(f"Unsupported or invalid WAV audio: {exc}") from exc

    if sample_rate <= 0 or n_channels <= 0:
        raise ValueError("Invalid WAV header parameters")

    if sample_width == 1:
        audio = (np.frombuffer(raw_frames, dtype=np.uint8).astype(np.float32) - 128.0) / 128.0
    elif sample_width == 2:
        audio = np.frombuffer(raw_frames, dtype=np.int16).astype(np.float32) / 32768.0
    elif sample_width == 4:
        audio = np.frombuffer(raw_frames, dtype=np.int32).astype(np.float32) / 2147483648.0
    else:
        raise ValueError(f"Unsupported WAV sample width: {sample_width} bytes")

    if n_channels > 1:
        audio = audio.reshape(-1, n_channels).mean(axis=1)

    if len(audio) == 0:
        raise ValueError("Audio contains zero frames")

    if sample_rate != target_sr:
        gcd = int(np.gcd(sample_rate, target_sr))
        up = target_sr // gcd
        down = sample_rate // gcd
        audio = resample_poly(audio, up, down).astype(np.float32)
        sample_rate = target_sr

    duration = float(len(audio) / sample_rate)
    return DecodedAudio(samples=audio, sample_rate=sample_rate, duration_seconds=duration)
