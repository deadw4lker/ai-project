package com.voiceguard.app.detection

import kotlin.math.max
import kotlin.math.roundToInt

data class CombinedRiskResult(
  val overallScore: Double,
  val overallPercent: Int,
  val riskLevel: RiskLevel,
  val voiceConfidenceLabel: String,
  val keywordPercent: Int,
  val disclaimer: String = DeepfakeResult.DEFAULT_DISCLAIMER
)

/**
 * Combines deepfake voice probability [0, 0.99], scam keyword score [0, 0.99],
 * and optional pre-answer call signals (unknownCaller, callerReputationScore)
 * into an overall scam risk assessment. Never claims 100% certainty.
 */
object RiskScoreCombiner {

  private const val VOICE_WEIGHT = 0.60
  private const val KEYWORD_WEIGHT = 0.40
  private const val UNKNOWN_CALLER_WEAK_BUMP = 0.15

  fun combine(
    aiVoiceProbability: Double?,
    keywordScore: Double,
    unknownCaller: Boolean = false,
    callerReputationScore: Double = 0.0
  ): CombinedRiskResult {
    val safeKeyword = keywordScore.coerceIn(0.0, 0.99)
    val safeReputation = callerReputationScore.coerceIn(0.0, 0.99)
    val keywordPct = (safeKeyword * 100).roundToInt().coerceIn(0, 99)

    val safeVoice = aiVoiceProbability?.coerceIn(0.0, 0.99)
    val voiceLabel = if (safeVoice == null) {
      "Audio upload disabled (keyword check only)"
    } else {
      val voicePct = (safeVoice * 100).roundToInt().coerceIn(1, 99)
      when {
        safeVoice >= 0.65 -> "Likely AI voice ($voicePct%)"
        safeVoice >= 0.35 -> "Uncertain / mixed voice ($voicePct%)"
        else -> "Likely human voice ($voicePct% AI)"
      }
    }

    val baseCombined = if (safeVoice == null) {
      safeKeyword
    } else {
      val weighted = VOICE_WEIGHT * safeVoice + KEYWORD_WEIGHT * safeKeyword
      val synergyBoost = if (safeVoice >= 0.40 && safeKeyword >= 0.30) {
        0.15 * minOf(safeVoice, safeKeyword)
      } else {
        0.0
      }
      val singleSignalFloor = max(safeVoice * 0.80, safeKeyword * 0.85)
      max(weighted + synergyBoost, singleSignalFloor)
    }

    // Unknown caller alone stays informational (max 0.15); reputation + unknown escalates.
    val preAnswerScore = when {
      safeReputation > 0.0 -> {
        val unknownBoost = if (unknownCaller) 0.10 else 0.0
        (safeReputation * 0.90 + unknownBoost).coerceIn(0.0, 0.99)
      }
      unknownCaller -> UNKNOWN_CALLER_WEAK_BUMP
      else -> 0.0
    }

    val rawCombined = max(
      baseCombined + if (safeReputation > 0.0) safeReputation * 0.15 else 0.0,
      preAnswerScore
    )
    val overallScore = rawCombined.coerceIn(0.0, 0.99)
    val overallPercent = (overallScore * 100).roundToInt().coerceIn(0, 99)

    val riskLevel = when {
      overallScore >= 0.65 -> RiskLevel.HIGH
      overallScore >= 0.35 -> RiskLevel.MEDIUM
      else -> RiskLevel.LOW
    }

    return CombinedRiskResult(
      overallScore = overallScore,
      overallPercent = overallPercent,
      riskLevel = riskLevel,
      voiceConfidenceLabel = voiceLabel,
      keywordPercent = keywordPct
    )
  }
}
