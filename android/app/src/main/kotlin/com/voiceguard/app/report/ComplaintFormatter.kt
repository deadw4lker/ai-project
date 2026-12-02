package com.voiceguard.app.report

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportInput(
  val callerNumber: String,
  val timestampMillis: Long,
  val durationSeconds: Int,
  val overallRiskPercent: Int,
  val aiVoicePercent: Int,
  val riskLevel: String,
  val matchedKeywords: List<String>,
  val transcript: String
)

/**
 * Generates structured complaint text for user review before copying, sharing as PDF,
 * or submitting via 1930 / cybercrime.gov.in / Sanchar Saathi Chakshu.
 */
object ComplaintFormatter {

  fun formatComplaint(input: ReportInput): String {
    val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a z", Locale.getDefault())
      .format(Date(input.timestampMillis))
    val caller = input.callerNumber.trim().ifEmpty { "Unknown / Not provided" }
    val keywords = if (input.matchedKeywords.isEmpty()) {
      "None flagged"
    } else {
      input.matchedKeywords.joinToString(", ")
    }
    val excerpt = input.transcript.trim().let {
      when {
        it.isEmpty() -> "No transcript captured"
        it.length > 500 -> it.take(500) + "..."
        else -> it
      }
    }

    return buildString {
      appendLine("VOICEGUARD SUSPECTED SCAM / DEEPFAKE CALL REPORT")
      appendLine("================================================")
      appendLine("Caller Phone Number : $caller")
      appendLine("Date & Time         : $dateStr")
      appendLine("Call/Audio Duration : ${input.durationSeconds} seconds")
      appendLine("Overall Scam Risk   : ${input.riskLevel} (${input.overallRiskPercent.coerceIn(0, 99)}%)")
      appendLine("AI Voice Likelihood : ${input.aiVoicePercent.coerceIn(0, 99)}% (probabilistic estimate)")
      appendLine("Matched Scam Phrases: $keywords")
      appendLine()
      appendLine("Transcript Excerpt:")
      appendLine(excerpt)
      appendLine()
      appendLine("User Confirmation & Disclaimer:")
      appendLine(
        "Automated deepfake/scam scores are assistive estimates and not 100% definitive proof. " +
          "The complainant has reviewed these details prior to submission."
      )
    }
  }
}
