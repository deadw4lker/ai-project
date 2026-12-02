package com.voiceguard.app.recordings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingVerdictAggregatorTest {

  @Test
  fun shortSyntheticSegmentInsideLongerCallFlagsLikelyAi() {
    val probs = List(20) { 0.12 } + List(12) { 0.84 } + List(10) { 0.14 }
    val channel = RecordingVerdictAggregator.aggregateChannel(
      channelIndex = 0,
      speechWindowProbabilities = probs,
      speechSeconds = probs.size
    )
    val verdict = RecordingVerdictAggregator.selectHigherRiskChannel(listOf(channel))

    assertEquals(RecordingVerdict.LIKELY_AI, verdict.verdict)
    assertEquals(12, verdict.longestConsecutiveHighSeconds)
    assertTrue(verdict.scorePercent in 65..99)
    assertTrue(verdict.reasons.any { it.contains("12 second(s)") })
    assertTrue(verdict.isExperimental)
  }

  @Test
  fun allRealWindowsProduceLikelyRealVoice() {
    val probs = List(15) { 0.11 }
    val channel = RecordingVerdictAggregator.aggregateChannel(0, probs, probs.size)
    val verdict = RecordingVerdictAggregator.selectHigherRiskChannel(listOf(channel))

    assertEquals(RecordingVerdict.LIKELY_REAL, verdict.verdict)
    assertTrue(verdict.label.startsWith("Likely real voice"))
    assertTrue(verdict.scorePercent < 35)
  }

  @Test
  fun allFakeWindowsProduceLikelyAiCappedAt99Percent() {
    val probs = List(12) { 0.99 }
    val channel = RecordingVerdictAggregator.aggregateChannel(0, probs, probs.size)
    val verdict = RecordingVerdictAggregator.selectHigherRiskChannel(
      listOf(channel),
      transcript = "CBI digital arrest share OTP immediately",
      modelPassedShipGates = true
    )

    assertEquals(RecordingVerdict.LIKELY_AI, verdict.verdict)
    assertTrue(verdict.scorePercent <= 99)
    assertFalse(verdict.label.contains("100%"))
    assertTrue(verdict.matchedKeywords.contains("CBI"))
    assertFalse(verdict.isExperimental)
  }

  @Test
  fun silenceReturnsInconclusive() {
    val emptyCh = RecordingVerdictAggregator.aggregateChannel(0, emptyList(), 0)

    val vEmpty = RecordingVerdictAggregator.selectHigherRiskChannel(listOf(emptyCh))

    assertEquals(RecordingVerdict.INCONCLUSIVE, vEmpty.verdict)
    assertTrue(vEmpty.label.contains("Inconclusive"))
  }

  @Test
  fun singleShortSpeechWindowStillProducesVerdict() {
    val shortCh = RecordingVerdictAggregator.aggregateChannel(0, listOf(0.92), speechSeconds = 1)

    val vShort = RecordingVerdictAggregator.selectHigherRiskChannel(listOf(shortCh))

    assertEquals(RecordingVerdict.LIKELY_AI, vShort.verdict)
    assertTrue(vShort.label.startsWith("Likely AI voice"))
    assertTrue(vShort.scorePercent >= 65)
  }

  @Test
  fun stereoChannelSelectionReportsHigherRiskChannel() {
    val ch0Real = RecordingVerdictAggregator.aggregateChannel(0, List(10) { 0.10 }, 10)
    val ch1Fake = RecordingVerdictAggregator.aggregateChannel(1, List(10) { 0.86 }, 10)

    val verdict = RecordingVerdictAggregator.selectHigherRiskChannel(listOf(ch0Real, ch1Fake))
    assertEquals(1, verdict.selectedChannelIndex)
    assertEquals(2, verdict.channelCount)
    assertEquals(RecordingVerdict.LIKELY_AI, verdict.verdict)
    assertTrue(verdict.reasons.any { it.contains("Channel 2 of 2") })
  }
}
