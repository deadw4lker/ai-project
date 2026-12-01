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
 * Combines deepfake voice probability [0, 0.99] and scam keyword score [0, 0.99]
 * into an overall scam risk assessment. Never claims 100% certainty.
 */
object RiskScoreCombiner {

  private const val VOICE_WEIGHT = 0.60
  private const val KEYWORD_WEIGHT = 0.40

  fun combine(
    aiVoiceProbability: Double?,
    keywordScore: Double
  ): CombinedRiskResult {
    val safeKeyword = keywordScore.coerceIn(0.0, 0.99)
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

    val rawCombined = if (safeVoice == null) {
      safeKeyword
    } else {
      val weighted = VOICE_WEIGHT * safeVoice + KEYWORD_WEIGHT * safeKeyword
      // Synergy boost when both synthetic voice and scam phrases appear together
      val synergyBoost = if (safeVoice >= 0.40 && safeKeyword >= 0.30) {
        0.15 * minOf(safeVoice, safeKeyword)
      } else {
        0.0
      }
      // Strong single-signal safeguard so an explicit "digital arrest + OTP" script
      // or a 90% synthetic voice isn't overly suppressed when the other signal is quiet.
      val singleSignalFloor = max(safeVoice * 0.80, safeKeyword * 0.85)
      max(weighted + synergyBoost, singleSignalFloor)
    }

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
