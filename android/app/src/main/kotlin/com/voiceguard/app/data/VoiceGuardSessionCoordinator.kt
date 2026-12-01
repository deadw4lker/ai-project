package com.voiceguard.app.data

import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import com.voiceguard.app.audio.AudioFileDecoder
import com.voiceguard.app.audio.LiveListenService
import com.voiceguard.app.audio.SpeechTranscriptionManager
import com.voiceguard.app.data.local.AnalysisHistoryDao
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.data.prefs.UserPreferencesRepository
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.detection.DeepfakeResult
import com.voiceguard.app.detection.RemoteBackendDetector
import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.detection.RiskScoreCombiner
import com.voiceguard.app.detection.ScamKeywordDetector
import com.voiceguard.app.detection.VoiceDeepfakeDetector
import com.voiceguard.app.ui.live.LiveResultUiState
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Central coordinator connecting [LiveListenService], [AudioFileDecoder],
 * [SpeechTranscriptionManager], [VoiceDeepfakeDetector], [ScamKeywordDetector],
 * [RiskScoreCombiner], and Room history persistence.
 */
class VoiceGuardSessionCoordinator(
  private val context: Context,
  private val historyDao: AnalysisHistoryDao,
  private val preferences: UserPreferencesRepository,
  private val remoteDetector: RemoteBackendDetector,
  private val fileDecoder: AudioFileDecoder,
  private val speechManager: SpeechTranscriptionManager
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _liveState = MutableStateFlow(LiveResultUiState())
  val liveState: StateFlow<LiveResultUiState> = _liveState.asStateFlow()

  private val _selectedReportRecord = MutableStateFlow<AnalysisRecordEntity?>(null)
  val selectedReportRecord: StateFlow<AnalysisRecordEntity?> = _selectedReportRecord.asStateFlow()

  val historyRecords: Flow<List<AnalysisRecordEntity>> = historyDao.observeAll()
  val settings: Flow<UserSettings> = preferences.settings

  private var currentSettings = UserSettings()
  private var latestAiProbability: Double? = null
  private var peakAiProbability: Double = 0.0
  private var sessionStartMillis: Long = 0L
  private var sessionSavedAudioFile: File? = null

  init {
    scope.launch {
      preferences.settings.collect { currentSettings = it }
    }
    scope.launch {
      speechManager.transcript.collect { committed ->
        if (_liveState.value.isListening) {
          updateTranscriptAndRecombine(committed, speechManager.partialTranscript.value)
        }
      }
    }
    scope.launch {
      speechManager.partialTranscript.collect { partial ->
        if (_liveState.value.isListening) {
          updateTranscriptAndRecombine(speechManager.transcript.value, partial)
        }
      }
    }
    scope.launch {
      speechManager.statusNote.collect { note ->
        if (note != null && _liveState.value.isListening) {
          _liveState.update { it.copy(errorBanner = note) }
        }
      }
    }
  }

  fun startLiveSession() {
    sessionStartMillis = System.currentTimeMillis()
    latestAiProbability = null
    peakAiProbability = 0.0
    sessionSavedAudioFile = null
    if (currentSettings.storeRecordings) {
      val dir = File(context.filesDir, "recordings").apply { mkdirs() }
      sessionSavedAudioFile = File(dir, "live_${sessionStartMillis}.pcm.wav")
    }

    _liveState.value = LiveResultUiState(
      isListening = true,
      sourceLabel = "Live Speakerphone Monitor",
      statusMessage = if (currentSettings.uploadToServer) {
        "Listening in 5s rolling WAV chunks..."
      } else {
        "Listening (local keyword-only mode, upload OFF)..."
      },
      overallPercent = 0,
      voiceConfidenceLabel = if (currentSettings.uploadToServer) {
        "Waiting for first 5s audio chunk..."
      } else {
        "Audio upload disabled (keyword check only)"
      }
    )

    speechManager.start(currentSettings.speechLanguage)
    ContextCompat.startForegroundService(context, LiveListenService.startIntent(context))
  }

  fun stopLiveSession() {
    if (!_liveState.value.isListening) return
    speechManager.stop()
    context.startService(LiveListenService.stopIntent(context))

    val snapshot = _liveState.value
    _liveState.update {
      it.copy(
        isListening = false,
        statusMessage = "Session stopped and saved to History."
      )
    }

    if (snapshot.chunksProcessed > 0 || snapshot.transcript.isNotBlank()) {
      scope.launch {
        val record = persistCurrentResult(
          sourceType = "LIVE_LISTEN",
          durationSeconds = snapshot.durationSeconds.coerceAtLeast(1),
          transcript = snapshot.transcript,
          savedAudioPath = sessionSavedAudioFile?.takeIf { it.exists() }?.absolutePath
        )
        _selectedReportRecord.value = record
      }
    }
  }

  fun onAudioCaptureError(message: String) {
    _liveState.update {
      it.copy(
        isListening = false,
        statusMessage = "Audio capture failed.",
        errorBanner = message
      )
    }
    speechManager.stop()
  }

  suspend fun onLiveWavChunkCaptured(wavBytes: ByteArray) {
    val activeSettings = preferences.settings.first()
    if (activeSettings.storeRecordings) {
      sessionSavedAudioFile?.let { file ->
        runCatching {
          FileOutputStream(file, false).use { it.write(wavBytes) }
        }
      }
    }

    var chunkError: String? = null
    var disclaimer = DeepfakeResult.DEFAULT_DISCLAIMER
    if (activeSettings.uploadToServer) {
      val result = remoteDetector.analyzeChunk(wavBytes)
      result.onSuccess { deepfake ->
        latestAiProbability = deepfake.aiProbability
        peakAiProbability = max(peakAiProbability, deepfake.aiProbability)
        disclaimer = deepfake.disclaimer
      }.onFailure { err ->
        chunkError = "Backend unreachable (${err.message}). Using keyword check only."
      }
    } else {
      latestAiProbability = null
    }

    val currentTranscript = _liveState.value.transcript
    val keywordResult = ScamKeywordDetector.analyze(currentTranscript)
    val combined = RiskScoreCombiner.combine(latestAiProbability, keywordResult.score)

    _liveState.update { state ->
      state.copy(
        chunksProcessed = state.chunksProcessed + 1,
        durationSeconds = state.durationSeconds + 5,
        riskLevel = combined.riskLevel,
        overallPercent = combined.overallPercent,
        voiceConfidenceLabel = combined.voiceConfidenceLabel,
        keywordPercent = combined.keywordPercent,
        matchedKeywords = keywordResult.matchedLabels,
        disclaimer = disclaimer,
        errorBanner = chunkError ?: state.errorBanner
      )
    }
  }

  fun analyzeAudioFile(uri: Uri, optionalNotesOrTranscript: String = "") {
    scope.launch {
      _liveState.value = LiveResultUiState(
        isAnalyzingFile = true,
        sourceLabel = "Audio File Analysis",
        statusMessage = "Decoding audio file in memory (16 kHz mono WAV)...",
        overallPercent = 0,
        voiceConfidenceLabel = "Decoding audio..."
      )

      val decodedResult = fileDecoder.decodeUriToWavChunks(uri)
      if (decodedResult.isFailure) {
        val err = decodedResult.exceptionOrNull()?.message ?: "Failed to decode audio file."
        _liveState.update {
          it.copy(
            isAnalyzingFile = false,
            statusMessage = "File decoding failed.",
            errorBanner = err
          )
        }
        return@launch
      }

      val decoded = decodedResult.getOrThrow()
      val activeSettings = preferences.settings.first()
      var savedPath: String? = null
      if (activeSettings.storeRecordings && decoded.chunks.isNotEmpty()) {
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val outFile = File(dir, "file_${System.currentTimeMillis()}.wav")
        runCatching {
          FileOutputStream(outFile).use { it.write(decoded.chunks.first()) }
          savedPath = outFile.absolutePath
        }
      }

      val chunkProbs = mutableListOf<Double>()
      var lastDisclaimer = DeepfakeResult.DEFAULT_DISCLAIMER
      var backendWarning: String? = null

      if (activeSettings.uploadToServer) {
        for ((index, chunk) in decoded.chunks.withIndex()) {
          _liveState.update {
            it.copy(
              statusMessage = "Analyzing chunk ${index + 1} of ${decoded.chunks.size}...",
              chunksProcessed = index + 1
            )
          }
          remoteDetector.analyzeChunk(chunk).onSuccess { res ->
            chunkProbs.add(res.aiProbability)
            lastDisclaimer = res.disclaimer
          }.onFailure { err ->
            backendWarning = "Backend unreachable (${err.message})."
          }
        }
      }

      val aggregatedVoiceProb = if (chunkProbs.isNotEmpty()) {
        // Blend mean and peak so a short cloned segment inside a longer clip isn't hidden
        val avg = chunkProbs.average()
        val peak = chunkProbs.max()
        (0.6 * peak + 0.4 * avg).coerceIn(0.0, 0.99)
      } else {
        null
      }

      latestAiProbability = aggregatedVoiceProb
      peakAiProbability = aggregatedVoiceProb ?: 0.0

      val keywordResult = ScamKeywordDetector.analyze(optionalNotesOrTranscript)
      val combined = RiskScoreCombiner.combine(aggregatedVoiceProb, keywordResult.score)

      _liveState.value = LiveResultUiState(
        isListening = false,
        isAnalyzingFile = false,
        sourceLabel = "Audio File Analysis",
        statusMessage = "Analysis complete (${decoded.chunks.size} chunks, ${decoded.durationSeconds}s).",
        chunksProcessed = decoded.chunks.size,
        durationSeconds = decoded.durationSeconds,
        riskLevel = combined.riskLevel,
        overallPercent = combined.overallPercent,
        voiceConfidenceLabel = combined.voiceConfidenceLabel,
        keywordPercent = combined.keywordPercent,
        transcript = optionalNotesOrTranscript,
        matchedKeywords = keywordResult.matchedLabels,
        disclaimer = lastDisclaimer,
        errorBanner = backendWarning
      )

      val record = persistCurrentResult(
        sourceType = "FILE_ANALYSIS",
        durationSeconds = decoded.durationSeconds,
        transcript = optionalNotesOrTranscript,
        savedAudioPath = savedPath
      )
      _selectedReportRecord.value = record
    }
  }

  fun updateManualTranscriptAndRescore(text: String) {
    val keywordResult = ScamKeywordDetector.analyze(text)
    val combined = RiskScoreCombiner.combine(latestAiProbability, keywordResult.score)
    _liveState.update {
      it.copy(
        transcript = text,
        keywordPercent = combined.keywordPercent,
        overallPercent = combined.overallPercent,
        riskLevel = combined.riskLevel,
        voiceConfidenceLabel = combined.voiceConfidenceLabel,
        matchedKeywords = keywordResult.matchedLabels
      )
    }
    val currentReport = _selectedReportRecord.value
    if (currentReport != null && !_liveState.value.isListening) {
      scope.launch {
        val updated = currentReport.copy(
          transcript = text,
          keywordScore = keywordResult.score,
          overallScore = combined.overallScore,
          riskLevel = combined.riskLevel.name,
          matchedKeywordsCsv = keywordResult.matchedLabels.joinToString("|")
        )
        historyDao.insert(updated)
        _selectedReportRecord.value = updated
      }
    }
  }

  fun runSamplePreviewCheck() {
    val sampleProbs = listOf(0.24, 0.54, 0.78)
    val nextProb = sampleProbs[_liveState.value.chunksProcessed % sampleProbs.size]
    latestAiProbability = nextProb
    peakAiProbability = max(peakAiProbability, nextProb)
    val keywordResult = ScamKeywordDetector.analyze(_liveState.value.transcript)
    val combined = RiskScoreCombiner.combine(nextProb, keywordResult.score)
    _liveState.update {
      it.copy(
        chunksProcessed = it.chunksProcessed + 1,
        durationSeconds = it.durationSeconds + 5,
        riskLevel = combined.riskLevel,
        overallPercent = combined.overallPercent,
        voiceConfidenceLabel = combined.voiceConfidenceLabel,
        keywordPercent = combined.keywordPercent,
        matchedKeywords = keywordResult.matchedLabels
      )
    }
  }

  fun prepareReportFromCurrentSession() {
    val state = _liveState.value
    if (_selectedReportRecord.value == null || state.isListening) {
      _selectedReportRecord.value = AnalysisRecordEntity(
        timestampMillis = System.currentTimeMillis(),
        durationSeconds = state.durationSeconds,
        sourceType = if (state.sourceLabel.contains("File")) "FILE_ANALYSIS" else "LIVE_LISTEN",
        aiProbability = latestAiProbability ?: 0.0,
        keywordScore = state.keywordPercent / 100.0,
        overallScore = state.overallPercent / 100.0,
        riskLevel = state.riskLevel.name,
        voiceConfidenceLabel = state.voiceConfidenceLabel,
        transcript = state.transcript,
        matchedKeywordsCsv = state.matchedKeywords.joinToString("|")
      )
    }
  }

  fun selectRecordForReport(record: AnalysisRecordEntity) {
    _selectedReportRecord.value = record
  }

  fun updateReportCallerNumber(number: String) {
    val current = _selectedReportRecord.value ?: return
    val updated = current.copy(callerNumber = number)
    _selectedReportRecord.value = updated
    if (current.id > 0) {
      scope.launch { historyDao.updateCallerNumber(current.id, number) }
    }
  }

  fun deleteHistoryRecord(id: Long) {
    scope.launch { historyDao.deleteById(id) }
  }

  fun deleteAllHistory() {
    scope.launch {
      historyDao.deleteAll()
      File(context.filesDir, "recordings").deleteRecursively()
      File(context.cacheDir, "reports").deleteRecursively()
    }
  }

  fun clearAllAppData() {
    scope.launch {
      historyDao.deleteAll()
      File(context.filesDir, "recordings").deleteRecursively()
      File(context.cacheDir, "reports").deleteRecursively()
      preferences.resetPreferences()
      _selectedReportRecord.value = null
      _liveState.value = LiveResultUiState()
    }
  }

  suspend fun testBackendConnection(url: String): Result<String> =
    remoteDetector.checkHealth(url)

  suspend fun setServerUrl(url: String) = preferences.setServerUrl(url)
  suspend fun setStoreRecordings(enabled: Boolean) = preferences.setStoreRecordings(enabled)
  suspend fun setUploadToServer(enabled: Boolean) = preferences.setUploadToServer(enabled)
  suspend fun setConsentAccepted(accepted: Boolean) = preferences.setConsentAccepted(accepted)
  suspend fun setSpeechLanguage(language: String) = preferences.setSpeechLanguage(language)

  private fun updateTranscriptAndRecombine(committed: String, partial: String) {
    val combinedText = listOf(committed, partial).filter { it.isNotBlank() }.joinToString(" ")
    val keywordResult = ScamKeywordDetector.analyze(combinedText)
    val combined = RiskScoreCombiner.combine(latestAiProbability, keywordResult.score)
    _liveState.update {
      it.copy(
        transcript = combinedText,
        keywordPercent = combined.keywordPercent,
        overallPercent = combined.overallPercent,
        riskLevel = combined.riskLevel,
        voiceConfidenceLabel = combined.voiceConfidenceLabel,
        matchedKeywords = keywordResult.matchedLabels
      )
    }
  }

  private suspend fun persistCurrentResult(
    sourceType: String,
    durationSeconds: Int,
    transcript: String,
    savedAudioPath: String?
  ): AnalysisRecordEntity {
    val keywordResult = ScamKeywordDetector.analyze(transcript)
    val combined = RiskScoreCombiner.combine(latestAiProbability, keywordResult.score)
    val entity = AnalysisRecordEntity(
      timestampMillis = System.currentTimeMillis(),
      durationSeconds = durationSeconds,
      sourceType = sourceType,
      aiProbability = (latestAiProbability ?: 0.0).coerceIn(0.0, 0.99),
      keywordScore = keywordResult.score,
      overallScore = combined.overallScore,
      riskLevel = combined.riskLevel.name,
      voiceConfidenceLabel = combined.voiceConfidenceLabel,
      transcript = transcript,
      matchedKeywordsCsv = keywordResult.matchedLabels.joinToString("|"),
      savedAudioPath = savedAudioPath
    )
    val rowId = historyDao.insert(entity)
    return entity.copy(id = rowId)
  }
}
