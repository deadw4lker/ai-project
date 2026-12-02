# VoiceGuard

**VoiceGuard** is an Android app (Kotlin + Jetpack Compose, Material 3, `minSdk 26`) paired with a Python FastAPI inference backend for detecting AI-generated/deepfake voices and English/Hindi phone scam patterns, plus an assisted complaint-reporting helper.

> **Disclaimer**: Automated voice deepfake and scam risk scores are probabilistic estimates. Background noise, phone speaker distortion, and audio codecs can cause false positives or false negatives. VoiceGuard never claims 100% certainty and never files complaints automatically.

---

## Project Structure

```text
.
├── android/                  # Android Studio Gradle project (Kotlin + Jetpack Compose)
│   └── app/src/main/kotlin/com/voiceguard/app/
│       ├── audio/            # LiveListenService (5s 16kHz mono WAV), WavEncoder, AudioFileDecoder, SpeechRecognizer
│       ├── detection/        # VoiceDeepfakeDetector, RemoteBackendDetector, OnDeviceTfliteDetectorStub,
│       │                     # ScamKeywordDetector (EN + HI), RiskScoreCombiner
│       ├── data/             # Room DB (AnalysisRecordEntity, DAO), DataStore prefs, VoiceGuardSessionCoordinator
│       ├── report/           # ComplaintFormatter, ReportPdfExporter (PdfDocument + FileProvider)
│       └── ui/               # Home, LiveResult, Report, History, Settings, ConsentDialog, RiskMeterCard
├── backend/                  # Python FastAPI deepfake inference service
│   ├── app/
│   │   ├── main.py           # GET /health, POST /analyze
│   │   ├── audio.py          # 16kHz mono WAV decoding & resampling
│   │   └── model.py          # Wav2Vec2/AASIST-style classifier (HF Transformers + acoustic placeholder)
│   ├── tests/test_api.py     # FastAPI TestClient unit tests
│   ├── requirements.txt
│   └── Dockerfile
└── README.md
```

---

## Features Implemented

1. **Live Listen Mode (`LiveListenService`)**
   - Foreground microphone service (`foregroundServiceType="microphone"`) capturing speakerphone audio in **5-second rolling 16 kHz mono WAV chunks** completely in memory.
   - Requests `RECORD_AUDIO` and `POST_NOTIFICATIONS` (Android 13+) and shows an explicit consent dialog before first use.
2. **Analyze File Mode (`AudioFileDecoder`)**
   - Pick any voice note, WhatsApp audio, or call recording via Android's document picker.
   - Decodes WAV directly or compressed formats (MP3, M4A, OGG, AAC) via `MediaExtractor`/`MediaCodec` in memory into 5-second 16 kHz mono WAV chunks.
3. **Deepfake Voice Detection (`POST /analyze`)**
   - Sends WAV chunks to the FastAPI backend and returns `{ ai_probability, risk_level, confidence_label, disclaimer }`.
   - Displays a live **Low / Medium / High** risk meter (e.g., `"Likely AI voice (78%)"`, capped below 100%) with an explicit accuracy disclaimer.
   - `VoiceDeepfakeDetector` interface is decoupled so `RemoteBackendDetector` can be swapped for an on-device `.tflite` model (`OnDeviceTfliteDetectorStub`).
4. **English & Hindi Scam Phrase Detection + Combined Risk**
   - `SpeechTranscriptionManager` uses Android `SpeechRecognizer` (`en-IN`, `hi-IN`, `en-US`).
   - `ScamKeywordDetector` scans English, Devanagari Hindi, and Hinglish fraud terms (`OTP`, `digital arrest`, `KYC update`, `CBI`, `police`, `anydesk`, `gift card`, `urgent transfer`, `account blocked`, `ओटीपी`, `डिजिटल अरेस्ट`, `केवाईसी`, `सीबीआई`, `खाता बंद`, etc.).
   - `RiskScoreCombiner` merges voice score + keyword score into a bounded overall risk level (`0–99%`).
5. **Report Helper (Human-in-the-Loop)**
   - Generates a structured complaint with optional caller number, date/time, duration, risk score, matched phrases, and transcript excerpt.
   - Actions: **Copy Text**, **Share PDF**, **Call 1930**, **Open cybercrime.gov.in**, **Open Sanchar Saathi (Chakshu)**.
   - Requires explicit user confirmation before opening external portals or the phone dialer.
6. **History & Privacy**
   - Room database (`voiceguard.db`) stores past analyses with single-item and **Delete All** controls.
   - Audio is processed strictly in memory by default (`storeRecordings = false`).
   - Settings screen provides toggles for **Store Audio Recordings Locally**, **Upload Audio Chunks to Server**, **Clear All Data**, server URL configuration, and a **Call-Recording Consent Laws** notice.

---

## 1. Running the FastAPI Backend

### Option A: Local Python
```bash
cd backend
python -m venv .venv
# Windows PowerShell: .venv\Scripts\Activate.ps1
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt

# Fast startup using the deterministic acoustic placeholder classifier:
uvicorn app.main:app --host 0.0.0.0 --port 8000

# Optional: enable Hugging Face wav2vec2 deepfake model download & inference:
# PowerShell: $env:VOICEGUARD_USE_HF="true"; uvicorn app.main:app --host 0.0.0.0 --port 8000
# bash:       VOICEGUARD_USE_HF=true uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Verify the server:
```bash
curl http://localhost:8000/health
```

### Option B: Docker
```bash
cd backend
docker build -t voiceguard-backend .
docker run --rm -p 8000:8000 voiceguard-backend
```

---

## 2. Opening & Running the Android App

1. Open **Android Studio** -> **Open** -> select the `android/` directory.
2. Wait for Gradle Sync to finish (requires **JDK 17+** and Android SDK Platform 36, `minSdk 26`).
3. Run the `app` configuration on an Android emulator or physical device.

### Pointing the App to Your Backend URL
1. Open the **Settings** tab inside VoiceGuard.
2. Enter your backend URL:
   - **Android Emulator**: `http://10.0.2.2:8000` (default)
   - **Physical Android Phone on same Wi-Fi**: `http://<YOUR_PC_LAN_IP>:8000` (e.g., `http://192.168.1.42:8000`)
   - **USB debugging with `adb reverse`**: run `adb reverse tcp:8000 tcp:8000` and use `http://127.0.0.1:8000`
3. Tap **Test** to verify `/health` connectivity, then **Save URL**.

---

## 3. Running Tests

### Backend (`pytest`)
```bash
cd backend
python -m pytest -v
```

### Android Unit Tests (`ScamKeywordDetector`, `RiskScoreCombiner`, `WavEncoder`, `ComplaintFormatter`)
```bash
cd android
# Windows:
.\gradlew.bat testDebugUnitTest assembleDebug
# macOS/Linux:
./gradlew testDebugUnitTest assembleDebug
```
