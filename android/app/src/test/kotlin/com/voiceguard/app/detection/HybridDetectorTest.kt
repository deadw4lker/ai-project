package com.voiceguard.app.detection

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class StubDetector(
  private val prob: Double,
  private val gate: CompletableDeferred<Unit>? = null
) : VoiceDeepfakeDetector {
  var callCount = 0
  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> {
    callCount++
    gate?.await()
    return Result.success(
      DeepfakeResult(
        aiProbability = prob,
        confidenceLabel = "Test (${(prob * 100).toInt()}%)",
        modelName = "stub",
        mode = "stub",
        durationSeconds = 3.0
      )
    )
  }
}

class HybridDetectorTest {

  @Test
  fun confidentLocalScoreSkipsBackendEvenWhenUploadIsEnabled() = runTest {
    val local = StubDetector(0.85)
    val remote = StubDetector(0.10)
    val hybrid = HybridDetector(
      localDetector = local,
      remoteDetector = remote,
      uploadEnabledProvider = { true },
      networkAvailableProvider = { true }
    )

    val res = hybrid.analyzeChunk(ByteArray(10)).getOrThrow()
    assertEquals(0.85, res.aiProbability, 1e-6)
    assertEquals("on-device only", res.mode)
    assertEquals(0, remote.callCount)
  }

  @Test
  fun uncertainLocalScoreCallsBackendWhenUploadAndNetworkAreOn() = runTest {
    val local = StubDetector(0.52)
    val remote = StubDetector(0.82)
    val hybrid = HybridDetector(
      localDetector = local,
      remoteDetector = remote,
      uploadEnabledProvider = { true },
      networkAvailableProvider = { true }
    )

    val res = hybrid.analyzeChunk(ByteArray(10)).getOrThrow()
    assertEquals(0.82, res.aiProbability, 1e-6)
    assertEquals("hybrid (local + backend)", res.mode)
    assertEquals(1, remote.callCount)
  }

  @Test
  fun uncertainLocalScoreDegradesGracefullyWhenUploadOffOrOffline() = runTest {
    val local = StubDetector(0.52)
    val remote = StubDetector(0.82)
    val hybrid = HybridDetector(
      localDetector = local,
      remoteDetector = remote,
      uploadEnabledProvider = { false },
      networkAvailableProvider = { true }
    )

    val res = hybrid.analyzeChunk(ByteArray(10)).getOrThrow()
    assertEquals(0.52, res.aiProbability, 1e-6)
    assertEquals("on-device only", res.mode)
    assertTrue(res.confidenceLabel.contains("on-device only"))
    assertEquals(0, remote.callCount)
  }

  @Test
  fun concurrentRemoteRequestsAreDroppedInsteadOfQueued() = runTest {
    val gate = CompletableDeferred<Unit>()
    val local = StubDetector(0.50)
    val remote = StubDetector(0.81, gate = gate)
    val hybrid = HybridDetector(
      localDetector = local,
      remoteDetector = remote,
      uploadEnabledProvider = { true },
      networkAvailableProvider = { true }
    )

    val first = async { hybrid.analyzeChunk(ByteArray(10)) }
    testScheduler.runCurrent()
    val second = hybrid.analyzeChunk(ByteArray(10)).getOrThrow()
    assertEquals("on-device only", second.mode)
    assertEquals(1, remote.callCount)

    gate.complete(Unit)
    val firstRes = first.await().getOrThrow()
    assertEquals("hybrid (local + backend)", firstRes.mode)
  }
}
