package com.voiceguard.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "analysis_history")
data class AnalysisRecordEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val timestampMillis: Long,
  val durationSeconds: Int,
  val sourceType: String, // "LIVE_LISTEN", "FILE_ANALYSIS", "SMS_LINK", "CALL_SCREEN", "AUTO_RECORDING"
  val callerNumber: String = "",
  val aiProbability: Double,
  val keywordScore: Double,
  val overallScore: Double,
  val riskLevel: String,
  val voiceConfidenceLabel: String,
  val transcript: String,
  val matchedKeywordsCsv: String,
  val savedAudioPath: String? = null,
  val senderId: String = "",
  val expandedUrl: String = "",
  val reasonsCsv: String = "",
  val isExperimental: Boolean = true
) {
  val matchedKeywordsList: List<String>
    get() = matchedKeywordsCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }

  val reasonsList: List<String>
    get() = reasonsCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }
}
