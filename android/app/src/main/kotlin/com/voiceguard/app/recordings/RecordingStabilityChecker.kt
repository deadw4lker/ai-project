package com.voiceguard.app.recordings

import com.voiceguard.app.data.local.ProcessedRecordingEntity
import java.util.Locale

/**
 * Pure-Kotlin helper for supported recording formats, 2-second write-stability checks,
 * and Room deduplication by URI + size + lastModified.
 */
object RecordingStabilityChecker {

  val supportedExtensions: Set<String> = setOf("wav", "mp3", "m4a", "aac", "ogg", "amr", "3gp")
  const val MIN_VALID_BYTES = 1024L

  fun isSupportedRecordingName(fileName: String?): Boolean {
    if (fileName.isNullOrBlank()) return false
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in supportedExtensions
  }

  /**
   * File is considered ready only after size and lastModified remain unchanged across a ~2s interval.
   */
  fun isFileStable(
    firstSizeBytes: Long,
    firstLastModified: Long,
    secondSizeBytes: Long,
    secondLastModified: Long,
    minSizeBytes: Long = MIN_VALID_BYTES
  ): Boolean {
    if (firstSizeBytes < minSizeBytes || secondSizeBytes < minSizeBytes) return false
    return firstSizeBytes == secondSizeBytes && firstLastModified == secondLastModified
  }

  fun shouldProcessCandidate(
    existing: ProcessedRecordingEntity?,
    sizeBytes: Long,
    lastModifiedMillis: Long
  ): Boolean {
    if (existing == null) return true
    // Re-process only if the file was modified or resized since last check
    return existing.sizeBytes != sizeBytes || existing.lastModifiedMillis != lastModifiedMillis
  }
}
