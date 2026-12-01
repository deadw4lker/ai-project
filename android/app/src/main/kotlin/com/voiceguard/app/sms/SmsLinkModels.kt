package com.voiceguard.app.sms

import kotlinx.serialization.Serializable

@Serializable
enum class LinkVerdict {
  SAFE,
  SUSPICIOUS,
  DANGEROUS
}

@Serializable
enum class SmsCategory(val displayName: String) {
  SAFE("Safe / Informational"),
  PHISHING("Phishing Link"),
  KYC("Fake KYC / Account Block"),
  FAKE_COURIER("Fake Courier / Customs"),
  LOAN("Predatory / Fake Loan"),
  LOTTERY("Lottery / Prize Scam"),
  DIGITAL_ARREST("Digital Arrest / Police Impersonation")
}

enum class SenderTrustLevel(val label: String) {
  TRAI_VERIFIED_HEADER("Valid TRAI Header Format"),
  LOCAL_CONTACT("Saved Contact"),
  PERSONAL_NUMBER_INSTITUTION_MISMATCH("Personal Number Claiming Bank/Gov"),
  COMMUNITY_REPORTED("Matched Community Fraud Hash"),
  UNKNOWN("Unknown / Unverified Sender")
}

data class UrlFinding(
  val originalUrl: String,
  val expandedUrl: String,
  val host: String,
  val isShortener: Boolean,
  val isIpLiteral: Boolean,
  val hasRiskyTld: Boolean,
  val hasPunycodeOrHomograph: Boolean,
  val lookalikeOfBrand: String?,
  val safeBrowsingThreat: String? = null,
  val sslValid: Boolean? = null,
  val domainAgeDays: Int? = null,
  val riskScore: Double,
  val reasons: List<String>
)

data class SmsLinkAnalysisResult(
  val verdict: LinkVerdict,
  val category: SmsCategory,
  val overallScore: Double,
  val overallPercent: Int,
  val senderTrust: SenderTrustLevel,
  val senderHashPreview: String?,
  val urls: List<UrlFinding>,
  val matchedKeywords: List<String>,
  val reasons: List<String>,
  val advisoryExplanation: String? = null,
  val safetyAdvice: String,
  val disclaimer: String =
    "Assessment only — not definitive proof. Never open suspicious links or share OTP/UPI PIN."
)
