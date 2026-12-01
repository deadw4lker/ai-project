package com.voiceguard.app.recordings

import com.voiceguard.app.data.local.ProcessedRecordingEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingStabilityCheckerTest {

  @Test
  fun fileStabilityRequiresMatchingSizeAndTimestampAndMinimumSize() {
    assertFalse(RecordingStabilityChecker.isFileStable(512L, 1000L, 512L, 1000L))
    assertFalse(RecordingStabilityChecker.isFileStable(4096L, 1000L, 8192L, 1000L))
    assertFalse(RecordingStabilityChecker.isFileStable(4096L, 1000L, 4096L, 1002L))
    assertTrue(RecordingStabilityChecker.isFileStable(4096L, 1000L, 4096L, 1000L))
  }

  @Test
  fun supportsAllCallRecordingExtensions() {
    listOf("call.wav", "rec.MP3", "voice.m4a", "audio.aac", "note.ogg", "amr_call.amr", "clip.3gp")
      .forEach { name ->
        assertTrue(RecordingStabilityChecker.isSupportedRecordingName(name))
      }
    assertFalse(RecordingStabilityChecker.isSupportedRecordingName("notes.txt"))
    assertFalse(RecordingStabilityChecker.isSupportedRecordingName(null))
  }

  @Test
  fun processedFileTrackingSkipsUnchangedFilesAndReprocessesModifiedOnes() {
    val uri = "content://com.android.externalstorage.documents/tree/primary/call.m4a"
    val existing = ProcessedRecordingEntity(
      uriString = uri,
      displayName = "call.m4a",
      sizeBytes = 64_000L,
      lastModifiedMillis = 1_700_000_000L,
      processedAtMillis = 1_700_000_500L,
      status = "ANALYZED"
    )

    assertTrue(RecordingStabilityChecker.shouldProcessCandidate(null, 64_000L, 1_700_000_000L))
    assertFalse(RecordingStabilityChecker.shouldProcessCandidate(existing, 64_000L, 1_700_000_000L))
    assertTrue(RecordingStabilityChecker.shouldProcessCandidate(existing, 68_000L, 1_700_000_000L))
    assertTrue(RecordingStabilityChecker.shouldProcessCandidate(existing, 64_000L, 1_700_005_000L))
  }
}
