package com.voiceguard.app.detection

import kotlinx.serialization.Serializable

@Serializable
enum class RiskLevel {
  LOW,
  MEDIUM,
  HIGH
}

data class DeepfakeResult(
  val aiProbability: Double,
  val confidenceLabel: String,
  val modelName: String,
  val mode: String,
  val durationSeconds: Double,
  val disclaimer: String = DEFAULT_DISCLAIMER
) {
  companion object {
    const val DEFAULT_DISCLAIMER =
      "Automated results are probabilistic estimates and can be wrong due to speaker distortion, " +
        "noise, or codec compression. Never treat this score as 100% proof."
  }
}

/**
 * Abstraction for deepfake voice detection.
 *
 * Swap [RemoteBackendDetector] for an on-device TFLite implementation (see
 * [OnDeviceTfliteDetectorStub]) without changing the UI, service, or scoring pipeline.
 */
interface VoiceDeepfakeDetector {
  suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult>
}

/**
 * Dummy detector used for offline/preview/initial Live Listen testing before connecting
 * to the FastAPI backend or an on-device TFLite model.
 */
class DummyDeepfakeDetector : VoiceDeepfakeDetector {
  private var step = 0

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> {
    val sampleProbabilities = listOf(0.24, 0.52, 0.78, 0.81)
    val prob = sampleProbabilities[step % sampleProbabilities.size]
    step += 1
    val pct = (prob * 100).toInt().coerceIn(1, 99)
    val label = when {
      prob >= 0.65 -> "Likely AI voice ($pct%)"
      prob >= 0.35 -> "Uncertain / mixed signals ($pct%)"
      else -> "Likely human voice ($pct% AI)"
    }
    return Result.success(
      DeepfakeResult(
        aiProbability = prob,
        confidenceLabel = label,
        modelName = "Simulated Preview Detector",
        mode = "dummy_preview",
        durationSeconds = 5.0
      )
    )
  }
}
