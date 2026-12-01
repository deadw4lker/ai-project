package com.voiceguard.app.detection

import java.util.Locale

data class MatchedScamPhrase(
  val phrase: String,
  val weight: Double,
  val language: String
)

data class KeywordAnalysisResult(
  val score: Double,
  val matchedPhrases: List<MatchedScamPhrase>
) {
  val matchedLabels: List<String>
    get() = matchedPhrases.map { it.phrase }
}

/**
 * Pure-Kotlin scam phrase detector covering English, Hindi (Devanagari), and Hinglish
 * common fraud patterns (OTP theft, digital arrest, KYC scams, remote access apps).
 */
object ScamKeywordDetector {

  private data class KeywordRule(
    val phrase: String,
    val displayLabel: String,
    val weight: Double,
    val language: String,
    val isAsciiWord: Boolean = false
  )

  private val rules = listOf(
    // High-severity impersonation / remote access / credential theft
    KeywordRule("digital arrest", "digital arrest", 0.36, "en"),
    KeywordRule("डिजिटल अरेस्ट", "डिजिटल अरेस्ट (digital arrest)", 0.36, "hi"),
    KeywordRule("anydesk", "anydesk", 0.35, "en", isAsciiWord = true),
    KeywordRule("teamviewer", "teamviewer", 0.35, "en", isAsciiWord = true),
    KeywordRule("quicksupport", "quicksupport", 0.34, "en", isAsciiWord = true),
    KeywordRule("screen share", "screen share", 0.30, "en"),
    KeywordRule("स्क्रीन शेयर", "स्क्रीन शेयर (screen share)", 0.30, "hi"),
    KeywordRule("otp", "OTP", 0.32, "en", isAsciiWord = true),
    KeywordRule("one time password", "one time password", 0.32, "en"),
    KeywordRule("ओटीपी", "ओटीपी (OTP)", 0.32, "hi"),
    KeywordRule("upi pin", "UPI PIN", 0.34, "en"),
    KeywordRule("cvv", "CVV", 0.32, "en", isAsciiWord = true),
    KeywordRule("arrest warrant", "arrest warrant", 0.32, "en"),
    KeywordRule("अरेस्ट वारंट", "अरेस्ट वारंट (arrest warrant)", 0.32, "hi"),

    // Medium-high scam phrases (English + Hindi)
    KeywordRule("kyc update", "KYC update", 0.28, "en"),
    KeywordRule("kyc expire", "KYC expire", 0.28, "en"),
    KeywordRule("केवाईसी", "केवाईसी (KYC)", 0.28, "hi"),
    KeywordRule("cbi", "CBI", 0.28, "en", isAsciiWord = true),
    KeywordRule("सीबीआई", "सीबीआई (CBI)", 0.28, "hi"),
    KeywordRule("customs", "customs", 0.24, "en", isAsciiWord = true),
    KeywordRule("money laundering", "money laundering", 0.30, "en"),
    KeywordRule("parcel seized", "parcel seized", 0.28, "en"),
    KeywordRule("gift card", "gift card", 0.28, "en"),
    KeywordRule("गिफ्ट कार्ड", "गिफ्ट कार्ड (gift card)", 0.28, "hi"),
    KeywordRule("urgent transfer", "urgent transfer", 0.30, "en"),
    KeywordRule("तुरंत ट्रांसफर", "तुरंत ट्रांसफर (urgent transfer)", 0.30, "hi"),
    KeywordRule("तुरंत पैसे", "तुरंत पैसे (urgent money)", 0.28, "hi"),
    KeywordRule("account blocked", "account blocked", 0.28, "en"),
    KeywordRule("account freeze", "account freeze", 0.28, "en"),
    KeywordRule("खाता बंद", "खाता बंद (account blocked)", 0.28, "hi"),
    KeywordRule("खाता ब्लॉक", "खाता ब्लॉक (account blocked)", 0.28, "hi"),
    KeywordRule("sim block", "SIM block", 0.26, "en"),
    KeywordRule("सिम बंद", "सिम बंद (SIM block)", 0.26, "hi"),

    // Supporting pressure / authority terms
    KeywordRule("police", "police", 0.20, "en", isAsciiWord = true),
    KeywordRule("पुलिस", "पुलिस (police)", 0.20, "hi"),
    KeywordRule("trai", "TRAI", 0.22, "en", isAsciiWord = true),
    KeywordRule("rbi", "RBI", 0.18, "en", isAsciiWord = true),
    KeywordRule("aadhaar", "Aadhaar", 0.18, "en", isAsciiWord = true),
    KeywordRule("आधार", "आधार (Aadhaar)", 0.18, "hi"),
    KeywordRule("pan card", "PAN card", 0.18, "en"),
    KeywordRule("पैन कार्ड", "पैन कार्ड (PAN card)", 0.18, "hi"),
    KeywordRule("verification code", "verification code", 0.22, "en"),
    KeywordRule("कोड बताओ", "कोड बताओ (share code)", 0.26, "hi"),
    KeywordRule("पैसे भेजो", "पैसे भेजो (send money)", 0.25, "hi")
  )

  fun analyze(transcript: String): KeywordAnalysisResult {
    if (transcript.isBlank()) {
      return KeywordAnalysisResult(score = 0.0, matchedPhrases = emptyList())
    }

    val normalized = normalizeText(transcript)
    val matched = mutableListOf<MatchedScamPhrase>()

    for (rule in rules) {
      val hit = if (rule.isAsciiWord) {
        Regex("\\b${Regex.escape(rule.phrase)}\\b").containsMatchIn(normalized)
      } else {
        normalized.contains(rule.phrase)
      }
      if (hit) {
        matched.add(
          MatchedScamPhrase(
            phrase = rule.displayLabel,
            weight = rule.weight,
            language = rule.language
          )
        )
      }
    }

    if (matched.isEmpty()) {
      return KeywordAnalysisResult(score = 0.0, matchedPhrases = emptyList())
    }

    // Diminishing-returns aggregation capped at 0.99 (never 100%)
    val sortedWeights = matched.map { it.weight }.sortedDescending()
    var combined = 0.0
    sortedWeights.forEachIndexed { index, weight ->
      val decay = when (index) {
        0 -> 1.0
        1 -> 0.75
        2 -> 0.55
        else -> 0.35
      }
      combined += weight * decay
    }
    val bounded = combined.coerceIn(0.0, 0.99)
    return KeywordAnalysisResult(score = bounded, matchedPhrases = matched)
  }

  private fun normalizeText(raw: String): String {
    return raw
      .lowercase(Locale.ROOT)
      .replace(Regex("[\\p{Punct}]+"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }
}
