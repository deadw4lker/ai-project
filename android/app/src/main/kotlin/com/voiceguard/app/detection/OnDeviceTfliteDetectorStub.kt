package com.voiceguard.app.detection

import com.voiceguard.app.audio.WavEncoder

/**
 * Drop-in adapter stub for an on-device TensorFlow Lite / LiteRT AASIST or wav2vec2 model.
 *
 * To enable fully offline deepfake inference later:
 * 1. Add `org.tensorflow:tensorflow-lite` (or LiteRT) to `app/build.gradle.kts`.
 * 2. Place `voiceguard_aasist_int8.tflite` in `app/src/main/assets/`.
 * 3. Load the `Interpreter` in this class, feed normalized float32 samples from
 *    [WavEncoder.decodeWavToMono16k], and swap this class in `AppContainer`.
 */
class OnDeviceTfliteDetectorStub : VoiceDeepfakeDetector {

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> {
    val samples = WavEncoder.decodeWavToMono16k(wavBytes)
      ?: return Result.failure(IllegalArgumentException("Invalid WAV bytes for TFLite input"))

    // Placeholder: compute simple signal energy check until a .tflite asset is bundled
    val duration = samples.size.toDouble() / WavEncoder.SAMPLE_RATE_HZ
    return Result.failure(
      UnsupportedOperationException(
        "On-device TFLite model not yet bundled (received ${samples.size} samples, ${"%.1f".format(duration)}s). " +
          "Use RemoteBackendDetector or bundle voiceguard_aasist_int8.tflite."
      )
    )
  }
}
