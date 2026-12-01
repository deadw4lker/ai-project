package com.voiceguard.app.detection

import kotlin.math.roundToInt

data class SmoothedScoreSnapshot(
  val rawScore: Double,
  val smoothedScore: Double,
  val smoothedPercent: Int,
  val riskLevel: RiskLevel,
  val alertActive: Boolean,
  val shouldTriggerHeadsUpAlert: Boolean,
  val consecutiveHighWindows: Int
)

/**
 * Exponential Moving Average (EMA) smoother with hysteresis enter/exit thresholds
 * and sustained-duration alerting (~3 consecutive 1s-hop windows).
 */
class ScoreSmoother(
  private val alpha: Double = 0.35,
  private val maxHistory: Int = 8,
  private val highEnterThreshold: Double = 0.65,
  private val highExitThreshold: Double = 0.52,
  private val mediumEnterThreshold: Double = 0.35,
  private val mediumExitThreshold: Double = 0.26,
  private val sustainedHighWindowsRequired: Int = 3
) {
  init {
    require(alpha in 0.05..1.0) { "alpha must be in [0.05, 1.0]" }
    require(highExitThreshold < highEnterThreshold) { "highExitThreshold must be < highEnterThreshold" }
    require(mediumExitThreshold < mediumEnterThreshold) { "mediumExitThreshold must be < mediumEnterThreshold" }
  }

  private val recentScores = ArrayDeque<Double>()
  private var currentEma: Double? = null
  private var currentRiskLevel: RiskLevel = RiskLevel.LOW
  private var consecutiveHighWindows: Int = 0
  private var alertActive: Boolean = false

  fun update(rawScore: Double): SmoothedScoreSnapshot {
    val boundedRaw = rawScore.coerceIn(0.0, 0.99)
    if (recentScores.size >= maxHistory) {
      recentScores.removeFirst()
    }
    recentScores.addLast(boundedRaw)

    val ema = currentEma?.let { prev ->
      (alpha * boundedRaw + (1.0 - alpha) * prev).coerceIn(0.0, 0.99)
    } ?: boundedRaw
    currentEma = ema

    // Hysteresis prevents rapid Low/Medium/High UI flicker around thresholds
    currentRiskLevel = when (currentRiskLevel) {
      RiskLevel.HIGH -> when {
        ema >= highExitThreshold -> RiskLevel.HIGH
        ema >= mediumExitThreshold -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
      }
      RiskLevel.MEDIUM -> when {
        ema >= highEnterThreshold -> RiskLevel.HIGH
        ema >= mediumExitThreshold -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
      }
      RiskLevel.LOW -> when {
        ema >= highEnterThreshold -> RiskLevel.HIGH
        ema >= mediumEnterThreshold -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
      }
    }

    if (ema >= highEnterThreshold) {
      consecutiveHighWindows += 1
    } else if (ema < highExitThreshold) {
      consecutiveHighWindows = 0
      alertActive = false
    }

    val wasAlertActive = alertActive
    if (consecutiveHighWindows >= sustainedHighWindowsRequired) {
      alertActive = true
    }

    val shouldNotify = alertActive && !wasAlertActive
    return SmoothedScoreSnapshot(
      rawScore = boundedRaw,
      smoothedScore = ema,
      smoothedPercent = (ema * 100).roundToInt().coerceIn(0, 99),
      riskLevel = currentRiskLevel,
      alertActive = alertActive,
      shouldTriggerHeadsUpAlert = shouldNotify,
      consecutiveHighWindows = consecutiveHighWindows
    )
  }

  fun reset() {
    recentScores.clear()
    currentEma = null
    currentRiskLevel = RiskLevel.LOW
    consecutiveHighWindows = 0
    alertActive = false
  }
}

/**
 * Rate limiter so repeated High-risk notifications + vibrations do not fire every second.
 */
class AlertRateLimiter(
  private val cooldownMillis: Long = 15_000L,
  private val clockMillis: () -> Long = System::currentTimeMillis
) {
  private var lastAlertMillis: Long = Long.MIN_VALUE

  fun tryAcquire(): Boolean {
    val now = clockMillis()
    if (lastAlertMillis == Long.MIN_VALUE || now - lastAlertMillis >= cooldownMillis) {
      lastAlertMillis = now
      return true
    }
    return false
  }

  fun reset() {
    lastAlertMillis = Long.MIN_VALUE
  }
}
