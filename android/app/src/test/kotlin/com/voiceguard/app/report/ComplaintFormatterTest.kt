package com.voiceguard.app.report

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComplaintFormatterTest {

  @Test
  fun formatsComplaintWithAllRequiredFieldsAndDisclaimer() {
    val text = ComplaintFormatter.formatComplaint(
      ReportInput(
        callerNumber = "+91 9876543210",
        timestampMillis = 1_760_000_000_000L,
        durationSeconds = 45,
        overallRiskPercent = 86,
        aiVoicePercent = 82,
        riskLevel = "HIGH",
        matchedKeywords = listOf("digital arrest", "OTP", "CBI"),
        transcript = "Sir this is CBI calling, share your OTP immediately."
      )
    )

    assertTrue(text.contains("+91 9876543210"))
    assertTrue(text.contains("45 seconds"))
    assertTrue(text.contains("HIGH (86%)"))
    assertTrue(text.contains("82%"))
    assertTrue(text.contains("digital arrest, OTP, CBI"))
    assertTrue(text.contains("share your OTP immediately"))
    assertTrue(text.contains("not 100% definitive proof"))
    assertFalse(text.contains("100% certainty"))
  }
}
