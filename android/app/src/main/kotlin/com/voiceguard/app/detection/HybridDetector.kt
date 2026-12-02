package com.voiceguard.app.detection

import kotlinx.coroutines.sync.Mutex

/**
 * Hybrid deepfake inference orchestrator:
 * 1. Runs the on-device detector first.
 * 2. Calls the remote backend ONLY when local probability is in the uncertain band [0.40, 0.70]
 *    AND uploadToServer is ON AND network is available.
 * 3. Limits concurrent backend requests to 1 (non-blocking lock drops/skips overlapping remote
 *    calls rather than building an unbounded queue) and degrades gracefully to "on-device only".
 */
class HybridDetector(
  private val localDetector: VoiceDeepfakeDetector,
  private val remoteDetector: VoiceDeepfakeDetector,
  private val uploadEnabledProvider: () -> Boolean,
  private val networkAvailableProvider: () -> Boolean,
  private val uncertainLow: Double = 0.40,
  private val uncertainHigh: Double = 0.70
) : VoiceDeepfakeDetector {

  private val remoteInFlightMutex = Mutex()

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> {
    val localAttempt = localDetector.analyzeChunk(wavBytes)
    val localResult = localAttempt.getOrElse {
      // If local detector cannot run (e.g., unimplemented stub), try backend if allowed
      return if (uploadEnabledProvider() && networkAvailableProvider()) {
        tryRemoteOrFail(wavBytes, fallback = null)
      } else {
        Result.failure(it)
      }
    }

    val isUncertain = localResult.aiProbability in uncertainLow..uncertainHigh
    if (!isUncertain || !uploadEnabledProvider() || !networkAvailableProvider()) {
      return Result.success(
        localResult.copy(
          mode = "on-device only",
          confidenceLabel = ensureOnDeviceTag(localResult.confidenceLabel)
        )
      )
    }

    return tryRemoteOrFail(wavBytes, fallback = localResult)
  }

  private suspend fun tryRemoteOrFail(
    wavBytes: ByteArray,
    fallback: DeepfakeResult?
  ): Result<DeepfakeResult> {
    // Non-blocking tryLock ensures stale windows never queue up behind an in-flight backend call
    if (!remoteInFlightMutex.tryLock()) {
      return if (fallback != null) {
        Result.success(
          fallback.copy(
            mode = "on-device only",
            confidenceLabel = ensureOnDeviceTag(fallback.confidenceLabel)
          )
        )
      } else {
        Result.failure(IllegalStateException("Remote inference busy; dropped stale window"))
      }
    }

    return try {
      val remote = remoteDetector.analyzeChunk(wavBytes)
      remote.map { res ->
        res.copy(mode = "hybrid (local + backend)")
      }.recoverCatching { err ->
        fallback?.copy(
          mode = "on-device only",
          confidenceLabel = ensureOnDeviceTag(fallback.confidenceLabel)
        ) ?: throw err
      }
    } finally {
      remoteInFlightMutex.unlock()
    }
  }

  private fun ensureOnDeviceTag(label: String): String =
    if (label.contains("on-device only", ignoreCase = true)) label else "$label (on-device only)"
}
