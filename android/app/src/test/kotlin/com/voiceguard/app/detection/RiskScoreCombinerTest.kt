package com.voiceguard.app.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskScoreCombinerTest {

  @Test
  fun lowVoiceAndZeroKeywordsYieldsLowRisk() {
    val result = RiskScoreCombiner.combine(aiVoiceProbability = 0.18, keywordScore = 0.0)
    assertEquals(RiskLevel.LOW, result.riskLevel)
    assertTrue(result.overallPercent < 35)
    assertTrue(result.voiceConfidenceLabel.contains("Likely human voice"))
  }

  @Test
  fun moderateSignalsYieldMediumRisk() {
    val result = RiskScoreCombiner.combine(aiVoiceProbability = 0.50, keywordScore = 0.30)
    assertEquals(RiskLevel.MEDIUM, result.riskLevel)
    assertTrue(result.overallPercent in 35..64)
  }

  @Test
  fun highVoiceAndScamKeywordsYieldHighRiskNever100Percent() {
    val result = RiskScoreCombiner.combine(aiVoiceProbability = 0.99, keywordScore = 0.99)
    assertEquals(RiskLevel.HIGH, result.riskLevel)
    assertTrue(result.overallScore <= 0.99)
    assertTrue(result.overallPercent <= 99)
    assertFalse(result.voiceConfidenceLabel.contains("100%"))
    assertTrue(result.voiceConfidenceLabel.contains("Likely AI voice"))
  }

  @Test
  fun nullVoiceProbabilityFallsBackToKeywordOnlyMode() {
    val result = RiskScoreCombiner.combine(aiVoiceProbability = null, keywordScore = 0.72)
    assertEquals(RiskLevel.HIGH, result.riskLevel)
    assertEquals(72, result.overallPercent)
    assertTrue(result.voiceConfidenceLabel.contains("Audio upload disabled"))
  }

  @Test
  fun combiningVoiceAndKeywordsIncreasesRiskOverVoiceAlone() {
    val voiceOnly = RiskScoreCombiner.combine(aiVoiceProbability = 0.55, keywordScore = 0.0)
    val combined = RiskScoreCombiner.combine(aiVoiceProbability = 0.55, keywordScore = 0.60)
    assertTrue(combined.overallScore > voiceOnly.overallScore)
  }

  @Test
  fun unknownCallerAloneStaysLowAndReportedReputationEscalatesCappedAt99() {
    val unknownOnly = RiskScoreCombiner.combine(
      aiVoiceProbability = null,
      keywordScore = 0.0,
      unknownCaller = true,
      callerReputationScore = 0.0
    )
    assertEquals(RiskLevel.LOW, unknownOnly.riskLevel)
    assertTrue(unknownOnly.overallPercent < 35)

    val reportedUnknown = RiskScoreCombiner.combine(
      aiVoiceProbability = null,
      keywordScore = 0.0,
      unknownCaller = true,
      callerReputationScore = 0.99
    )
    assertEquals(RiskLevel.HIGH, reportedUnknown.riskLevel)
    assertTrue(reportedUnknown.overallPercent <= 99)
  }
}
