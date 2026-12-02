package com.voiceguard.app.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreSmootherTest {

  @Test
  fun sustainsAlertOnlyAfterThreeConsecutiveHighWindowsAndUsesHysteresis() {
    val smoother = ScoreSmoother(
      alpha = 0.50,
      highEnterThreshold = 0.65,
      highExitThreshold = 0.52,
      sustainedHighWindowsRequired = 3
    )

    val s1 = smoother.update(0.80) // ema = 0.80 (high #1)
    assertEquals(RiskLevel.HIGH, s1.riskLevel)
    assertFalse(s1.shouldTriggerHeadsUpAlert)

    val s2 = smoother.update(0.80) // ema = 0.80 (high #2)
    assertFalse(s2.shouldTriggerHeadsUpAlert)

    val s3 = smoother.update(0.80) // ema = 0.80 (high #3 -> triggers sustained alert!)
    assertTrue(s3.alertActive)
    assertTrue(s3.shouldTriggerHeadsUpAlert)

    // Hysteresis: slight dip to ema = 0.58 stays HIGH because >= highExitThreshold (0.52)
    val s4 = smoother.update(0.36) // ema = 0.5*0.36 + 0.5*0.80 = 0.58
    assertEquals(RiskLevel.HIGH, s4.riskLevel)
    assertTrue(s4.alertActive)
    assertFalse(s4.shouldTriggerHeadsUpAlert)

    // Drop below exit threshold (0.52) exits HIGH
    val s5 = smoother.update(0.20) // ema = 0.5*0.20 + 0.5*0.58 = 0.39
    assertEquals(RiskLevel.MEDIUM, s5.riskLevel)
    assertFalse(s5.alertActive)
  }

  @Test
  fun rateLimiterRespectsCooldown() {
    var now = 1000L
    val limiter = AlertRateLimiter(cooldownMillis = 15_000L) { now }

    assertTrue(limiter.tryAcquire())
    now += 5_000L
    assertFalse(limiter.tryAcquire())
    now += 10_000L
    assertTrue(limiter.tryAcquire())
  }
}
