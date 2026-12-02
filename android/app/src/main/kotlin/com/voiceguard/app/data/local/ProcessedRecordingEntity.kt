package com.voiceguard.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "processed_recordings")
data class ProcessedRecordingEntity(
  @PrimaryKey val uriString: String,
  val displayName: String,
  val sizeBytes: Long,
  val lastModifiedMillis: Long,
  val processedAtMillis: Long,
  val status: String // "ANALYZED", "PROMPTED", "CORRUPT", "SKIPPED"
)
