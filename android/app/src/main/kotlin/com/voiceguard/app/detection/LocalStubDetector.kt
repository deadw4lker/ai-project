package com.voiceguard.app.detection

import com.voiceguard.app.audio.WavEncoder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lightweight on-device Phase 3 local detector stub implementing [VoiceDeepfakeDetector].
 * Replaced by real quantized TFLite AASIST/RawNet2 inference in Phase 4.
 */
class LocalStubDetector : VoiceDeepfakeDetector {

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> = runCatching {
    val samples = WavEncoder.decodeWavToMono16k(wavBytes)
      ?: throw IllegalArgumentException("Invalid WAV bytes for local detector")

    val duration = if (samples.isEmpty()) 0.0 else samples.size.toDouble() / WavEncoder.SAMPLE_RATE_HZ
    var sumSq = 0.0
    var diffSum = 0.0
    for (i in samples.indices) {
      val norm = samples[i] / 32768.0
      sumSq += norm * norm
      if (i > 0) {
        diffSum += abs(norm - (samples[i - 1] / 32768.0))
      }
    }
    val rms = if (samples.isEmpty()) 0.0 else sqrt(sumSq / samples.size)
    // Produce a bounded uncertain estimate (0.42..0.62) for active speech until TFLite is bundled
    val prob = if (rms < 0.005) {
      0.15
    } else {
      val avgDiff = diffSum / samples.size.coerceAtLeast(1)
      (0.42 + (avgDiff * 1.5).coerceAtMost(0.20)).coerceIn(0.05, 0.99)
    }
    val pct = (prob * 100).toInt().coerceIn(1, 99)
    val label = when {
      prob >= 0.65 -> "Likely AI voice ($pct%)"
      prob >= 0.35 -> "Uncertain ($pct%) — on-device only"
      else -> "Likely human voice ($pct% AI) — on-device only"
    }
    DeepfakeResult(
      aiProbability = prob,
      confidenceLabel = label,
      modelName = "On-device Heuristic Stub",
      mode = "on-device only",
      durationSeconds = duration
    )
  }
}
