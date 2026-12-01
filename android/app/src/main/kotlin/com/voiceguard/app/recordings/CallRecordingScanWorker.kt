package com.voiceguard.app.recordings

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.voiceguard.app.VoiceGuardApp
import com.voiceguard.app.data.local.ProcessedRecordingEntity
import java.io.FileNotFoundException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * WorkManager worker that scans the user-selected SAF call-recordings folder,
 * enforces 2-second file write stability, deduplicates via Room, and either
 * runs in-memory auto-analysis (when opted in) or posts "Analyze last call recording?".
 */
class CallRecordingScanWorker(
  appContext: Context,
  params: WorkerParameters
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? VoiceGuardApp ?: return Result.success()
    val container = app.container
    val settings = container.preferences.settings.first()
    val folderUriStr = settings.recordingsFolderUri.trim()
    if (folderUriStr.isEmpty()) return Result.success()

    val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull() ?: return Result.success()
    val hasGrant = applicationContext.contentResolver.persistedUriPermissions.any {
      it.uri == treeUri && it.isReadPermission
    }
    if (!hasGrant) {
      RecordingNotifier.showPermissionLostNotification(applicationContext)
      return Result.success()
    }

    val rootDir = runCatching { DocumentFile.fromTreeUri(applicationContext, treeUri) }.getOrNull()
    if (rootDir == null || !rootDir.canRead()) {
      RecordingNotifier.showPermissionLostNotification(applicationContext)
      return Result.success()
    }

    val candidates = runCatching {
      rootDir.listFiles()
        .filter { it.isFile && RecordingStabilityChecker.isSupportedRecordingName(it.name) }
        .sortedByDescending { it.lastModified() }
        .take(5)
    }.getOrElse {
      RecordingNotifier.showPermissionLostNotification(applicationContext)
      return Result.success()
    }

    val processedDao = container.database.processedRecordingDao()

    for (doc in candidates) {
      val uriStr = doc.uri.toString()
      val size1 = doc.length()
      val mod1 = doc.lastModified()
      val existing = processedDao.getByUri(uriStr)

      if (!RecordingStabilityChecker.shouldProcessCandidate(existing, size1, mod1)) {
        continue
      }

      // Wait ~2s to ensure the dialer/recorder has finished flushing the file to disk
      delay(2000L)
      val refreshed = runCatching { DocumentFile.fromSingleUri(applicationContext, doc.uri) }.getOrNull()
      if (refreshed == null || !refreshed.exists()) {
        // File was deleted mid-check; skip cleanly
        continue
      }
      val size2 = refreshed.length()
      val mod2 = refreshed.lastModified()
      if (!RecordingStabilityChecker.isFileStable(size1, mod1, size2, mod2)) {
        // Still being written; retry on next WorkManager run
        return Result.retry()
      }

      val fileName = refreshed.name ?: "call_recording"
      if (!settings.autoAnalyzeRecordings || !settings.recordingsConsentAccepted) {
        processedDao.upsert(
          ProcessedRecordingEntity(
            uriString = uriStr,
            displayName = fileName,
            sizeBytes = size2,
            lastModifiedMillis = mod2,
            processedAtMillis = System.currentTimeMillis(),
            status = "PROMPTED"
          )
        )
        RecordingNotifier.showAnalyzePromptNotification(
          context = applicationContext,
          recordingUriString = uriStr,
          fileName = fileName
        )
        break
      }

      val analysisResult = try {
        container.callRecordingAnalyzer.analyzeRecording(
          uri = doc.uri,
          displayName = fileName,
          sizeBytes = size2,
          lastModifiedMillis = mod2,
          sourceType = "AUTO_RECORDING"
        )
      } catch (_: FileNotFoundException) {
        continue
      }

      analysisResult.onSuccess { (record, verdict) ->
        container.sessionCoordinator.onRecordingAnalyzed(record)
        RecordingNotifier.showResultNotification(
          context = applicationContext,
          recordId = record.id,
          fileName = fileName,
          verdict = RecordingVerdictAnalysisSummary(
            verdict = verdict.verdict,
            label = verdict.label,
            topReason = verdict.reasons.firstOrNull() ?: verdict.disclaimer,
            isExperimental = verdict.isExperimental
          )
        )
      }
      break
    }

    return Result.success()
  }
}
