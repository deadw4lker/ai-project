package com.voiceguard.app.recordings

import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.detection.ScamKeywordDetector
import kotlin.math.max
import kotlin.math.roundToInt

enum class RecordingVerdict(val labelPrefix: String) {
  LIKELY_AI("Likely AI voice"),
  INCONCLUSIVE("Inconclusive"),
  LIKELY_REAL("Likely real voice")
}

data class ChannelVerdict(
  val channelIndex: Int,
  val verdict: RecordingVerdict,
  val score: Double,
  val scorePercent: Int,
  val riskLevel: RiskLevel,
  val speechSeconds: Int,
  val speechWindowCount: Int,
  val highWindowFraction: Double,
  val longestConsecutiveHighSeconds: Int,
  val reasons: List<String>
)

data class RecordingAnalysisVerdict(
  val verdict: RecordingVerdict,
  val label: String,
  val score: Double,
  val scorePercent: Int,
  val riskLevel: RiskLevel,
  val selectedChannelIndex: Int,
  val channelCount: Int,
  val speechSeconds: Int,
  val highWindowFraction: Double,
  val longestConsecutiveHighSeconds: Int,
  val matchedKeywords: List<String>,
  val reasons: List<String>,
  val isExperimental: Boolean,
  val disclaimer: String = "Assessment only — not definitive proof."
)

/**
 * Pure-Kotlin verdict aggregator for recorded call analysis across mono or stereo channels.
 */
object RecordingVerdictAggregator {

  private const val HIGH_THRESHOLD = 0.65
  private const val MIN_SPEECH_SECONDS = 3

  fun aggregateChannel(
    channelIndex: Int,
    speechWindowProbabilities: List<Double>,
    speechSeconds: Int,
    hopSeconds: Int = 1,
    highThreshold: Double = HIGH_THRESHOLD
  ): ChannelVerdict {
    if (speechWindowProbabilities.isEmpty() || speechSeconds < MIN_SPEECH_SECONDS) {
      return ChannelVerdict(
        channelIndex = channelIndex,
        verdict = RecordingVerdict.INCONCLUSIVE,
        score = 0.0,
        scorePercent = 0,
        riskLevel = RiskLevel.LOW,
        speechSeconds = speechSeconds,
        speechWindowCount = speechWindowProbabilities.size,
        highWindowFraction = 0.0,
        longestConsecutiveHighSeconds = 0,
        reasons = listOf("Less than 3 seconds of clear speech detected; result is inconclusive.")
      )
    }

    val bounded = speechWindowProbabilities.map { it.coerceIn(0.0, 0.99) }
    val highCount = bounded.count { it >= highThreshold }
    val highFraction = highCount.toDouble() / bounded.size.toDouble()

    var currentRun = 0
    var maxRun = 0
    for (p in bounded) {
      if (p >= highThreshold) {
        currentRun += 1
        if (currentRun > maxRun) maxRun = currentRun
      } else {
        currentRun = 0
      }
    }
    val longestHighSeconds = maxRun * hopSeconds
    val meanProb = bounded.average()
    val peakProb = bounded.max()

    val aggregatedScore = when {
      highFraction >= 0.45 || longestHighSeconds >= 4 ->
        max(meanProb, 0.65 + (highFraction * 0.25) + (longestHighSeconds * 0.015)).coerceIn(0.65, 0.99)
      highFraction >= 0.15 || meanProb >= 0.35 ->
        (0.55 * meanProb + 0.45 * peakProb).coerceIn(0.35, 0.64)
      else ->
        meanProb.coerceIn(0.01, 0.34)
    }

    val pct = (aggregatedScore * 100).roundToInt().coerceIn(1, 99)
    val verdict = when {
      aggregatedScore >= 0.65 -> RecordingVerdict.LIKELY_AI
      aggregatedScore >= 0.35 -> RecordingVerdict.INCONCLUSIVE
      else -> RecordingVerdict.LIKELY_REAL
    }
    val riskLevel = when (verdict) {
      RecordingVerdict.LIKELY_AI -> RiskLevel.HIGH
      RecordingVerdict.INCONCLUSIVE -> RiskLevel.MEDIUM
      RecordingVerdict.LIKELY_REAL -> RiskLevel.LOW
    }

    val reasons = buildList {
      val pctSpeech = (highFraction * 100).roundToInt()
      if (longestHighSeconds > 0) {
        add("Synthetic-sounding speech for $longestHighSeconds second(s) ($pctSpeech% of speech windows).")
      } else {
        add("Analyzed $speechSeconds second(s) of speech with low synthetic indicators ($pctSpeech% high windows).")
      }
    }

    return ChannelVerdict(
      channelIndex = channelIndex,
      verdict = verdict,
      score = aggregatedScore,
      scorePercent = pct,
      riskLevel = riskLevel,
      speechSeconds = speechSeconds,
      speechWindowCount = bounded.size,
      highWindowFraction = highFraction,
      longestConsecutiveHighSeconds = longestHighSeconds,
      reasons = reasons
    )
  }

  /**
   * Selects the higher-risk channel for stereo call recordings and integrates optional ASR keywords.
   */
  fun selectHigherRiskChannel(
    channelResults: List<ChannelVerdict>,
    transcript: String = "",
    modelPassedShipGates: Boolean = false
  ): RecordingAnalysisVerdict {
    val nonEmpty = channelResults.ifEmpty {
      listOf(aggregateChannel(0, emptyList(), 0))
    }

    val chosen = nonEmpty.maxWithOrNull(
      compareBy<ChannelVerdict> { it.score }
        .thenBy { it.longestConsecutiveHighSeconds }
        .thenBy { it.speechSeconds }
    )!!

    val keywordAnalysis = ScamKeywordDetector.analyze(transcript)
    val boostedScore = if (keywordAnalysis.score > 0.0) {
      max(chosen.score, (chosen.score * 0.70 + keywordAnalysis.score * 0.45)).coerceIn(0.0, 0.99)
    } else {
      chosen.score.coerceIn(0.0, 0.99)
    }

    val finalVerdict = when {
      chosen.speechSeconds < MIN_SPEECH_SECONDS && keywordAnalysis.score < 0.65 -> RecordingVerdict.INCONCLUSIVE
      boostedScore >= 0.65 -> RecordingVerdict.LIKELY_AI
      boostedScore >= 0.35 -> RecordingVerdict.INCONCLUSIVE
      else -> RecordingVerdict.LIKELY_REAL
    }
    val finalRiskLevel = when (finalVerdict) {
      RecordingVerdict.LIKELY_AI -> RiskLevel.HIGH
      RecordingVerdict.INCONCLUSIVE -> RiskLevel.MEDIUM
      RecordingVerdict.LIKELY_REAL -> RiskLevel.LOW
    }
    val pct = (boostedScore * 100).roundToInt().coerceIn(0, 99)

    val label = when (finalVerdict) {
      RecordingVerdict.LIKELY_AI -> "Likely AI voice ($pct%)"
      RecordingVerdict.INCONCLUSIVE -> if (chosen.speechSeconds < MIN_SPEECH_SECONDS) {
        "Inconclusive (<3s speech)"
      } else {
        "Inconclusive ($pct%)"
      }
      RecordingVerdict.LIKELY_REAL -> "Likely real voice ($pct% AI)"
    }

    val reasons = buildList {
      addAll(chosen.reasons)
      if (nonEmpty.size > 1) {
        add("Stereo audio: Channel ${chosen.channelIndex + 1} of ${nonEmpty.size} showed higher risk.")
      }
      if (keywordAnalysis.matchedLabels.isNotEmpty()) {
        add("Transcript scam keywords matched: ${keywordAnalysis.matchedLabels.joinToString(", ")}.")
      }
    }

    return RecordingAnalysisVerdict(
      verdict = finalVerdict,
      label = label,
      score = boostedScore,
      scorePercent = pct,
      riskLevel = finalRiskLevel,
      selectedChannelIndex = chosen.channelIndex,
      channelCount = nonEmpty.size,
      speechSeconds = chosen.speechSeconds,
      highWindowFraction = chosen.highWindowFraction,
      longestConsecutiveHighSeconds = chosen.longestConsecutiveHighSeconds,
      matchedKeywords = keywordAnalysis.matchedLabels,
      reasons = reasons,
      isExperimental = !modelPassedShipGates
    )
  }
}
