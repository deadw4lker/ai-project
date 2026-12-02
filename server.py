import json
import os
import tempfile

import numpy as np
import onnxruntime as ort
import soundfile as sf
from fastapi import FastAPI, File, UploadFile
from pydantic import BaseModel
from scipy.signal import resample_poly
from transformers import AutoTokenizer

app = FastAPI()

MODEL_PATH = os.path.join("models", "w2v2_aasist", "w2v2-aasist.onnx")
session = ort.InferenceSession(MODEL_PATH, providers=["CPUExecutionProvider"])
input_name = session.get_inputs()[0].name

TARGET_LEN = 64600  # 16 kHz * ~4.04s required by W2V2-AASIST


def pad_fixed(wav: np.ndarray, max_len: int = TARGET_LEN) -> np.ndarray:
    if len(wav) >= max_len:
        return wav[:max_len]
    num_repeats = (max_len // len(wav)) + 1
    return np.tile(wav, num_repeats)[:max_len]


def load_audio_16k_mono(path: str) -> np.ndarray:
    wav, sr = sf.read(path, dtype="float32", always_2d=False)
    if wav.ndim > 1:
        wav = np.mean(wav, axis=1)
    if len(wav) == 0:
        return wav
    if sr != 16000:
        gcd = int(np.gcd(sr, 16000))
        wav = resample_poly(wav, 16000 // gcd, sr // gcd).astype(np.float32)
    return wav


@app.get("/health")
def health():
    return {"status": "ok", "voice_model": MODEL_PATH, "sms_model": HORIZON_ONNX}


@app.post("/analyze-voice")
async def analyze_voice(file: UploadFile = File(...)):
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        tmp.write(await file.read())
        tmp_path = tmp.name

    try:
        wav = load_audio_16k_mono(tmp_path)
        if len(wav) == 0:
            return {"error": "Empty audio file"}

        wav_fixed = pad_fixed(wav.astype(np.float32))[None, :]  # shape: (1, 64600)
        logits = session.run(None, {input_name: wav_fixed})[0]   # shape: (1, 2)

        spoof_logit = float(logits[0][0])
        bona_fide_logit = float(logits[0][1])

        # Softmax confidence
        exp_logits = np.exp(logits[0] - np.max(logits[0]))
        probs = exp_logits / np.sum(exp_logits)

        return {
            "bona_fide_score": bona_fide_logit,
            "spoof_score": spoof_logit,
            "real_probability": round(float(probs[1]), 4),
            "fake_probability": round(float(probs[0]), 4),
            "verdict": "REAL" if bona_fide_logit > spoof_logit else "FAKE / DEEPFAKE",
        }
    finally:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)


# --- Load Horizon-Labs Phishing & Scam Detector (Quantized ONNX) ---
HORIZON_DIR = os.path.join("models", "horizon_sms")
HORIZON_ONNX = os.path.join(HORIZON_DIR, "onnx", "model_quantized.onnx")

with open(os.path.join(HORIZON_DIR, "config.json"), "r", encoding="utf-8") as f:
    horizon_cfg = json.load(f)
id2label = {int(k): v for k, v in horizon_cfg["id2label"].items()}

sms_tokenizer = AutoTokenizer.from_pretrained(HORIZON_DIR)
sms_session = ort.InferenceSession(HORIZON_ONNX, providers=["CPUExecutionProvider"])
sms_input_names = {inp.name for inp in sms_session.get_inputs()}


class SMSRequest(BaseModel):
    text: str
    fraud_threshold: float = 0.5  # Raise to 0.7-0.85 if genuine bank/OTP alerts trigger false alarms


@app.post("/analyze-sms")
async def analyze_sms(payload: SMSRequest):
    text = payload.text.strip()
    if not text:
        return {"error": "Empty SMS text"}

    encoded = sms_tokenizer(
        text,
        truncation=True,
        max_length=384,
        return_tensors="np",
    )
    ort_inputs = {k: v.astype(np.int64) for k, v in encoded.items() if k in sms_input_names}
    logits = sms_session.run(None, ort_inputs)[0][0]

    exp_logits = np.exp(logits - np.max(logits))
    probs = exp_logits / np.sum(exp_logits)
    scores = {id2label[i]: float(probs[i]) for i in range(len(probs))}

    fraud_score = scores.get("fraud", 0.0)
    spam_score = scores.get("spam", 0.0)
    legit_score = scores.get("legitimate", 0.0)
    unwanted_score = fraud_score + spam_score

    if fraud_score >= payload.fraud_threshold:
        verdict = "FRAUD / PHISHING"
    elif unwanted_score >= 0.5:
        verdict = "SPAM / PROMOTIONAL"
    else:
        verdict = "LEGITIMATE"

    return {
        "verdict": verdict,
        "fraud_probability": round(fraud_score, 4),
        "spam_probability": round(spam_score, 4),
        "legitimate_probability": round(legit_score, 4),
        "unwanted_score": round(unwanted_score, 4),
    }
