package com.voiceguard.app.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScamKeywordDetectorTest {

  @Test
  fun detectsEnglishScamKeywordsAndPhrases() {
    val transcript =
      "This is CBI officer. You are under digital arrest. Install AnyDesk and share your OTP for KYC update or urgent transfer via gift card."

    val result = ScamKeywordDetector.analyze(transcript)

    assertTrue(result.score >= 0.65)
    assertTrue(result.score <= 0.99)
    val labels = result.matchedLabels
    assertTrue(labels.contains("CBI"))
    assertTrue(labels.contains("digital arrest"))
    assertTrue(labels.contains("anydesk"))
    assertTrue(labels.contains("OTP"))
    assertTrue(labels.contains("KYC update"))
    assertTrue(labels.contains("urgent transfer"))
    assertTrue(labels.contains("gift card"))
  }

  @Test
  fun detectsHindiDevanagariScamPhrases() {
    val transcript = "मैं सीबीआई से बोल रहा हूँ, आपका खाता बंद हो जाएगा, तुरंत ट्रांसफर करें और ओटीपी बताएं।"

    val result = ScamKeywordDetector.analyze(transcript)

    assertTrue(result.score >= 0.55)
    assertTrue(result.score <= 0.99)
    val labels = result.matchedLabels
    assertTrue(labels.any { it.contains("सीबीआई") })
    assertTrue(labels.any { it.contains("खाता बंद") })
    assertTrue(labels.any { it.contains("तुरंत ट्रांसफर") })
    assertTrue(labels.any { it.contains("ओटीपी") })
  }

  @Test
  fun benignConversationProducesZeroScore() {
    val result = ScamKeywordDetector.analyze(
      "Hello mom, I am reaching home in twenty minutes. Please keep dinner warm."
    )
    assertEquals(0.0, result.score, 1e-6)
    assertTrue(result.matchedPhrases.isEmpty())
  }

  @Test
  fun asciiWordBoundariesAvoidFalsePositives() {
    val result = ScamKeywordDetector.analyze("We visited public parks and photogenic places.")
    assertEquals(0.0, result.score, 1e-6)
    assertTrue(result.matchedPhrases.isEmpty())
  }

  @Test
  fun blankTranscriptReturnsZero() {
    val result = ScamKeywordDetector.analyze("   ")
    assertEquals(0.0, result.score, 1e-6)
    assertTrue(result.matchedPhrases.isEmpty())
  }
}
