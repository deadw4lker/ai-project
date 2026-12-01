package com.voiceguard.app.calls

import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.detection.RiskScoreCombiner

enum class CallRiskLevel {
  SAFE,
  INFO_UNKNOWN,
  MEDIUM,
  HIGH
}

data class ScreeningDecision(
  val allowCall: Boolean,
  val silenceCall: Boolean,
  val rejectCall: Boolean
)

data class PreAnswerAssessment(
  val level: CallRiskLevel,
  val overallPercent: Int,
  val title: String,
  val message: String,
  val reasons: List<String>,
  val decision: ScreeningDecision
)

/**
 * Evaluates incoming call risk at ring time using only the phone number, local contacts check,
 * optional STIR/SHAKEN status (API 30+ weak signal), and optional salted-hash reputation score.
 *
 * Unknown number alone never triggers HIGH; calls are ALWAYS allowed unless the user explicitly
 * opted in to blocking/silencing HIGH-risk calls in Settings.
 */
object PreAnswerRiskEvaluator {

  // Matches android.telecom.Connection.VERIFICATION_STATUS_* values on API 30+
  const val VERIFICATION_NOT_VERIFIED = 0
  const val VERIFICATION_PASSED = 1
  const val VERIFICATION_FAILED = 2

  fun evaluate(
    rawNumber: String,
    contactStatus: ContactLookupStatus,
    stirShakenStatus: Int? = null,
    reputationScore: Double = 0.0,
    blockHighRiskCallsOptIn: Boolean = false
  ): PreAnswerAssessment {
    val norm = PhoneNumberNormalizer.normalize(rawNumber, defaultRegion = "IN")

    // Known saved contact: no warning, always allow.
    if (contactStatus == ContactLookupStatus.KNOWN_CONTACT) {
      return PreAnswerAssessment(
        level = CallRiskLevel.SAFE,
        overallPercent = 0,
        title = "Saved Contact",
        message = "Caller is in your local contacts.",
        reasons = listOf("Matched saved local contact."),
        decision = ScreeningDecision(allowCall = true, silenceCall = false, rejectCall = false)
      )
    }

    val reasons = mutableListOf<String>()
    val isUnknown = contactStatus != ContactLookupStatus.KNOWN_CONTACT
    if (contactStatus == ContactLookupStatus.UNKNOWN_CALLER) {
      reasons.add("Number is not in your local contacts.")
    } else {
      reasons.add("Contacts permission not granted (reduced mode: treating number as unverified).")
    }

    // Weak STIR/SHAKEN signal (API 30+): never decisive on its own
    var weakSignalAdjustment = 0.0
    when (stirShakenStatus) {
      VERIFICATION_FAILED -> {
        weakSignalAdjustment = 0.08
        reasons.add("Caller ID verification (STIR/SHAKEN) failed (weak signal).")
      }
      VERIFICATION_PASSED -> {
        weakSignalAdjustment = -0.02
        reasons.add("Caller ID carrier verification passed.")
      }
      VERIFICATION_NOT_VERIFIED -> {
        reasons.add("Caller ID carrier verification unavailable/not verified.")
      }
    }

    if (norm.isPossibleVoipOrInternational) {
      weakSignalAdjustment += 0.06
      reasons.add("International or VoIP-style number format.")
    }

    val safeRep = reputationScore.coerceIn(0.0, 0.99)
    if (safeRep > 0.0) {
      reasons.add("Salted number hash matched community fraud reports.")
    }

    val effectiveRep = (safeRep + if (safeRep > 0.0) weakSignalAdjustment else 0.0).coerceIn(0.0, 0.99)
    val combined = RiskScoreCombiner.combine(
      aiVoiceProbability = null,
      keywordScore = 0.0,
      unknownCaller = isUnknown,
      callerReputationScore = effectiveRep
    )

    // Enforce requirement: unknown caller alone must NEVER produce HIGH (nor MEDIUM).
    val level = when {
      safeRep <= 0.0 -> CallRiskLevel.INFO_UNKNOWN
      combined.riskLevel == RiskLevel.HIGH -> CallRiskLevel.HIGH
      combined.riskLevel == RiskLevel.MEDIUM -> CallRiskLevel.MEDIUM
      else -> CallRiskLevel.INFO_UNKNOWN
    }

    val (title, message) = when (level) {
      CallRiskLevel.HIGH ->
        "High-Risk Fraud Caller (${combined.overallPercent}%)" to
          "Reported scam pattern. Never share OTP, UPI PIN, or install remote-access apps."
      CallRiskLevel.MEDIUM ->
        "Suspicious Caller (${combined.overallPercent}%)" to
          "Number flagged in community reports. Stay cautious and never share OTP or PIN."
      CallRiskLevel.INFO_UNKNOWN ->
        "Unknown Caller" to
          "Unknown caller. Never share OTP, PIN, or install apps on request."
      CallRiskLevel.SAFE ->
        "Saved Contact" to "Caller is in your local contacts."
    }

    val shouldBlock = blockHighRiskCallsOptIn && level == CallRiskLevel.HIGH
    val decision = ScreeningDecision(
      allowCall = !shouldBlock,
      silenceCall = shouldBlock,
      rejectCall = false
    )

    return PreAnswerAssessment(
      level = level,
      overallPercent = combined.overallPercent,
      title = title,
      message = message,
      reasons = reasons,
      decision = decision
    )
  }
}
