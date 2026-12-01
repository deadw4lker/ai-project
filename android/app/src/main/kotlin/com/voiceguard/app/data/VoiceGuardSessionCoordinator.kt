package com.voiceguard.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.voiceguard.app.MainActivity
import com.voiceguard.app.audio.AudioFileDecoder
import com.voiceguard.app.audio.LiveAlertNotifier
import com.voiceguard.app.audio.LiveListenService
import com.voiceguard.app.audio.SpeechTranscriptionManager
import com.voiceguard.app.audio.VoiceActivityDetector
import com.voiceguard.app.audio.WavEncoder
import com.voiceguard.app.calls.CallRiskLevel
import com.voiceguard.app.calls.CallWarningNotifier
import com.voiceguard.app.calls.ContactLookupStatus
import com.voiceguard.app.calls.ContactsLookupProvider
import com.voiceguard.app.calls.HighRiskOverlayManager
import com.voiceguard.app.calls.PhoneNumberNormalizer
import com.voiceguard.app.calls.PreAnswerAssessment
import com.voiceguard.app.calls.PreAnswerRiskEvaluator
import com.voiceguard.app.calls.RemoteCallerReputationClient
import com.voiceguard.app.data.local.AnalysisHistoryDao
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.data.local.ProcessedRecordingDao
import com.voiceguard.app.data.prefs.UserPreferencesRepository
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.detection.AlertRateLimiter
import com.voiceguard.app.detection.DeepfakeResult
import com.voiceguard.app.detection.HybridDetector
import com.voiceguard.app.detection.RemoteBackendDetector
import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.detection.RiskScoreCombiner
import com.voiceguard.app.detection.ScamKeywordDetector
import com.voiceguard.app.detection.ScoreSmoother
import com.voiceguard.app.detection.WebSocketBackendDetector
import com.voiceguard.app.recordings.CallRecordingAnalyzer
import com.voiceguard.app.recordings.CallRecordingScheduler
import com.voiceguard.app.security.SecurityUtils
import com.voiceguard.app.sms.LinkVerdict
import com.voiceguard.app.sms.RemoteUrlAnalyzerClient
import com.voiceguard.app.sms.SmsLinkAnalysisResult
import com.voiceguard.app.sms.SmsLinkAnalyzer
import com.voiceguard.app.ui.live.LiveResultUiState
import com.voiceguard.app.ui.sms.LinkCheckerUiState
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Central coordinator connecting LiveListenService, CallScreeningService,
 * CallRecordingAnalyzer, AudioFileDecoder, SpeechTranscriptionManager, SMS/Link Analyzer,
 * and Room persistence.
 */
class VoiceGuardSessionCoordinator(
  private val context: Context,
  private val historyDao: AnalysisHistoryDao,
  private val processedDao: ProcessedRecordingDao,
  private val preferences: UserPreferencesRepository,
  private val remoteDetector: RemoteBackendDetector,
  private val hybridDetector: HybridDetector,
  private val streamingDetector: WebSocketBackendDetector,
  private val vad: VoiceActivityDetector,
  private val callRecordingAnalyzer: CallRecordingAnalyzer,
  private val remoteUrlClient: RemoteUrlAnalyzerClient,
  private val remoteCallerReputationClient: RemoteCallerReputationClient,
  private val contactsLookupProvider: ContactsLookupProvider,
  private val fileDecoder: AudioFileDecoder,
  private val speechManager: SpeechTranscriptionManager
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val liveWindowChannel = Channel<ShortArray>(capacity = Channel.CONFLATED)
  private val scoreSmoother = ScoreSmoother()
  private val alertRateLimiter = AlertRateLimiter(cooldownMillis = 15_000L)

  private val _liveState = MutableStateFlow(LiveResultUiState())
  val liveState: StateFlow<LiveResultUiState> = _liveState.asStateFlow()

  private val _linkState = MutableStateFlow(LinkCheckerUiState())
  val linkState: StateFlow<LinkCheckerUiState> = _linkState.asStateFlow()

  private val _openLinkCheckerEvent = MutableStateFlow(0)
  val openLinkCheckerEvent: StateFlow<Int> = _openLinkCheckerEvent.asStateFlow()

  private val _openLiveListenFlowEvent = MutableStateFlow(0)
  val openLiveListenFlowEvent: StateFlow<Int> = _openLiveListenFlowEvent.asStateFlow()

  private val _openRecordingDetailsEvent = MutableStateFlow(0)
  val openRecordingDetailsEvent: StateFlow<Int> = _openRecordingDetailsEvent.asStateFlow()

  private val _selectedRecordingRecord = MutableStateFlow<AnalysisRecordEntity?>(null)
  val selectedRecordingRecord: StateFlow<AnalysisRecordEntity?> = _selectedRecordingRecord.asStateFlow()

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
      for (pcmWindow in liveWindowChannel) {
        processLivePcmWindow(pcmWindow)
      }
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

  fun onRecordingAnalyzed(record: AnalysisRecordEntity) {
    _selectedRecordingRecord.value = record
  }

  fun analyzeRecordingUriExplicitly(uri: Uri, sourceType: String) {
    scope.launch {
      val doc = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
      val name = doc?.name ?: uri.lastPathSegment ?: "call_recording"
      val size = doc?.length() ?: 0L
      val mod = doc?.lastModified() ?: System.currentTimeMillis()

      callRecordingAnalyzer.analyzeRecording(
        uri = uri,
        displayName = name,
        sizeBytes = size,
        lastModifiedMillis = mod,
        sourceType = sourceType
      ).onSuccess { (record, _) ->
        _selectedRecordingRecord.value = record
        _openRecordingDetailsEvent.update { it + 1 }
      }.onFailure { err ->
        _liveState.update {
          it.copy(errorBanner = "Recording analysis failed: ${err.message}")
        }
      }
    }
  }

  fun openRecordingById(id: Long) {
    scope.launch {
      val all = historyDao.observeAll().first()
      val found = all.firstOrNull { it.id == id }
      if (found != null) {
        _selectedRecordingRecord.value = found
        _openRecordingDetailsEvent.update { it + 1 }
      }
    }
  }

  fun openRecordingDetails(record: AnalysisRecordEntity) {
    _selectedRecordingRecord.value = record
    _openRecordingDetailsEvent.update { it + 1 }
  }

  fun onRecordingsFolderPicked(uri: Uri) {
    scope.launch {
      preferences.setRecordingsFolderUri(uri.toString())
      CallRecordingScheduler.ensurePeriodicScanning(context)
      CallRecordingScheduler.triggerOneTimeScan(context)
    }
  }

  fun scanRecordingsFolderNow() {
    CallRecordingScheduler.triggerOneTimeScan(context)
  }

  fun onLivePcmWindowCaptured(pcm16Window: ShortArray) {
    liveWindowChannel.trySend(pcm16Window)
  }

  fun onAudioFocusLost() {
    if (_liveState.value.isListening) {
      _liveState.update {
        it.copy(statusMessage = "Audio focus interrupted by another call/app — waiting to resume...")
      }
    }
  }

  fun onAudioFocusRestored() {
    if (_liveState.value.isListening) {
      _liveState.update {
        it.copy(statusMessage = "Streaming 3s windows (1s hop) in memory...")
      }
    }
  }

  private suspend fun processLivePcmWindow(pcm16Window: ShortArray) {
    if (!_liveState.value.isListening) return

    val speechDetected = vad.hasSpeech(pcm16Window, WavEncoder.SAMPLE_RATE_HZ)
    if (!speechDetected) {
      _liveState.update { state ->
        state.copy(
          durationSeconds = state.durationSeconds + WavEncoder.STREAM_HOP_SECONDS,
          isSpeechDetected = false,
          statusMessage = "Listening... no speech detected"
        )
      }
      return
    }

    val wavBytes = WavEncoder.encodePcm16MonoWav(pcm16Window, WavEncoder.SAMPLE_RATE_HZ)
    val activeSettings = preferences.settings.first()
    if (activeSettings.storeRecordings) {
      sessionSavedAudioFile?.let { file ->
        runCatching {
          FileOutputStream(file, false).use { it.write(wavBytes) }
        }
      }
    }

    var disclaimer = DeepfakeResult.DEFAULT_DISCLAIMER
    var modeLabel = "on-device only"
    var chunkError: String? = null

    val detection = hybridDetector.analyzeChunk(wavBytes)
    detection.onSuccess { deepfake ->
      latestAiProbability = deepfake.aiProbability
      peakAiProbability = max(peakAiProbability, deepfake.aiProbability)
      disclaimer = deepfake.disclaimer
      modeLabel = deepfake.mode
    }.onFailure { err ->
      chunkError = "Voice model error (${err.message}); using keyword check only."
    }

    val currentTranscript = _liveState.value.transcript
    val keywordResult = ScamKeywordDetector.analyze(currentTranscript)
    val rawCombined = RiskScoreCombiner.combine(latestAiProbability, keywordResult.score)
    val smoothed = scoreSmoother.update(rawCombined.overallScore)

    if (smoothed.shouldTriggerHeadsUpAlert && alertRateLimiter.tryAcquire()) {
      LiveAlertNotifier.showSustainedHighRiskAlert(
        context = context,
        overallPercent = smoothed.smoothedPercent,
        voiceLabel = rawCombined.voiceConfidenceLabel
      )
    }

    _liveState.update { state ->
      state.copy(
        chunksProcessed = state.chunksProcessed + 1,
        durationSeconds = state.durationSeconds + WavEncoder.STREAM_HOP_SECONDS,
        statusMessage = "Streaming 3s windows (1s hop) — speech active",
        isSpeechDetected = true,
        inferenceModeLabel = modeLabel,
        sustainedAlertActive = smoothed.alertActive,
        riskLevel = smoothed.riskLevel,
        overallPercent = smoothed.smoothedPercent,
        voiceConfidenceLabel = rawCombined.voiceConfidenceLabel,
        keywordPercent = rawCombined.keywordPercent,
        matchedKeywords = keywordResult.matchedLabels,
        disclaimer = disclaimer,
        errorBanner = chunkError
      )
    }
  }

  suspend fun evaluateIncomingCall(
    rawNumber: String,
    stirShakenStatus: Int?
  ): PreAnswerAssessment {
    val activeSettings = preferences.settings.first()
    val contactStatus = if (activeSettings.warnUnknownCallers) {
      contactsLookupProvider.lookupNumber(rawNumber)
    } else {
      ContactLookupStatus.PERMISSION_DENIED
    }

    var reputationScore = 0.0
    if (contactStatus != ContactLookupStatus.KNOWN_CONTACT &&
      activeSettings.uploadToServer &&
      rawNumber.isNotBlank()
    ) {
      val norm = PhoneNumberNormalizer.normalize(rawNumber, defaultRegion = "IN")
      val lookupKey = norm.e164 ?: rawNumber.trim()
      val salt = preferences.getOrCreateDeviceSalt()
      remoteCallerReputationClient.checkHashedNumber(lookupKey, salt)
        .onSuccess { rep ->
          if (rep.reported) {
            reputationScore = rep.reputationScore
          }
        }
    }

    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = rawNumber,
      contactStatus = contactStatus,
      stirShakenStatus = stirShakenStatus,
      reputationScore = reputationScore,
      blockHighRiskCallsOptIn = activeSettings.blockHighRiskCalls
    )

    val shouldWarnUnknown = activeSettings.warnUnknownCallers || assessment.level != CallRiskLevel.INFO_UNKNOWN
    if (assessment.level != CallRiskLevel.SAFE && shouldWarnUnknown) {
      CallWarningNotifier.showWarning(context, assessment)
      HighRiskOverlayManager.showHighRiskOverlayIfPermitted(
        context = context,
        assessment = assessment,
        overlayOptInEnabled = activeSettings.highRiskOverlayEnabled
      )
      if (assessment.level == CallRiskLevel.MEDIUM || assessment.level == CallRiskLevel.HIGH) {
        val masked = if (rawNumber.length >= 4) "****${rawNumber.takeLast(4)}" else "Unknown"
        historyDao.insert(
          AnalysisRecordEntity(
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = 0,
            sourceType = "CALL_SCREEN",
            callerNumber = masked,
            aiProbability = 0.0,
            keywordScore = assessment.overallPercent / 100.0,
            overallScore = assessment.overallPercent / 100.0,
            riskLevel = assessment.level.name,
            voiceConfidenceLabel = assessment.title,
            transcript = assessment.reasons.joinToString(" | "),
            matchedKeywordsCsv = ""
          )
        )
      }
    }
    return assessment
  }

  fun onTriggerLiveListenFlowFromNotification() {
    _openLiveListenFlowEvent.update { it + 1 }
  }

  fun onSharedTextReceived(sharedText: String, subject: String = "") {
    if (sharedText.isBlank()) return
    _linkState.update {
      it.copy(
        senderInput = subject.take(40),
        messageInput = sharedText,
        statusMessage = "Loaded shared message — analyzing locally..."
      )
    }
    _openLinkCheckerEvent.update { it + 1 }
    analyzeSmsOrLink(subject.take(40), sharedText)
  }

  fun updateLinkSenderInput(sender: String) {
    _linkState.update { it.copy(senderInput = sender) }
  }

  fun updateLinkMessageInput(message: String) {
    _linkState.update { it.copy(messageInput = message) }
  }

  fun analyzeSmsOrLink(sender: String, messageText: String) {
    if (messageText.isBlank()) return
    scope.launch {
      val salt = preferences.getOrCreateDeviceSalt()
      val activeSettings = preferences.settings.first()

      val localResult = SmsLinkAnalyzer.analyzeLocal(
        messageText = messageText,
        sender = sender,
        deviceSalt = salt
      )
      _linkState.update {
        it.copy(
          senderInput = sender,
          messageInput = messageText,
          isInspectingRemote = activeSettings.uploadToServer && localResult.urls.isNotEmpty(),
          result = localResult,
          statusMessage = if (activeSettings.uploadToServer && localResult.urls.isNotEmpty()) {
            "Local L1–L4 analysis complete; checking URL expansion & Safe Browsing..."
          } else {
            "On-device L1–L4 analysis complete (server check ${if (activeSettings.uploadToServer) "not needed" else "OFF"})."
          }
        )
      }

      var finalResult = localResult
      if (activeSettings.uploadToServer && localResult.urls.isNotEmpty()) {
        val senderHash = if (sender.isNotBlank()) SecurityUtils.hashIdentifier(sender, salt) else null
        val updatedUrls = localResult.urls.toMutableList()
        var advisory: String? = null
        var remoteNote: String? = null

        for ((idx, finding) in localResult.urls.withIndex()) {
          remoteUrlClient.inspectUrl(finding.originalUrl, messageText, senderHash)
            .onSuccess { remote ->
              val mergedReasons = (finding.reasons + remote.reasons).distinct()
              val mergedScore = max(finding.riskScore, remote.riskScore).coerceIn(0.0, 0.99)
              updatedUrls[idx] = finding.copy(
                expandedUrl = remote.expandedUrl.ifBlank { finding.originalUrl },
                safeBrowsingThreat = remote.safeBrowsingThreat,
                sslValid = remote.sslValid,
                domainAgeDays = remote.domainAgeDays,
                riskScore = mergedScore,
                reasons = mergedReasons
              )
              if (!remote.advisoryExplanation.isNullOrBlank()) {
                advisory = remote.advisoryExplanation
              }
            }
            .onFailure { err ->
              remoteNote = "Backend URL check unavailable (${err.message}); showing on-device verdict."
            }
        }

        val maxUrlScore = updatedUrls.maxOfOrNull { it.riskScore } ?: localResult.overallScore
        val overall = max(localResult.overallScore, maxUrlScore).coerceIn(0.0, 0.99)
        val verdict = when {
          overall >= 0.65 -> LinkVerdict.DANGEROUS
          overall >= 0.35 -> LinkVerdict.SUSPICIOUS
          else -> LinkVerdict.SAFE
        }
        finalResult = localResult.copy(
          verdict = verdict,
          overallScore = overall,
          overallPercent = (overall * 100).roundToInt().coerceIn(0, 99),
          urls = updatedUrls,
          reasons = (localResult.reasons + updatedUrls.flatMap { it.reasons }).distinct(),
          advisoryExplanation = advisory
        )

        _linkState.update {
          it.copy(
            isInspectingRemote = false,
            result = finalResult,
            statusMessage = remoteNote ?: "Layered L1–L5 analysis complete."
          )
        }
      }

      if (finalResult.verdict != LinkVerdict.SAFE) {
        persistSmsLinkRecord(sender, messageText, finalResult)
      }
    }
  }

  suspend fun onIncomingSmsOrNotification(sender: String, body: String, source: String) {
    val activeSettings = preferences.settings.first()
    val allowed = when (source) {
      "NOTIFICATION_LISTENER" -> activeSettings.notificationScanEnabled
      "SMS_BROADCAST" -> activeSettings.smsReceiverEnabled
      else -> false
    }
    if (!allowed) return

    val salt = preferences.getOrCreateDeviceSalt()
    val res = SmsLinkAnalyzer.analyzeLocal(
      messageText = body,
      sender = sender,
      deviceSalt = salt
    )
    if (res.verdict != LinkVerdict.SAFE) {
      _linkState.update {
        it.copy(
          senderInput = sender,
          messageInput = body,
          result = res,
          statusMessage = "Flagged from $source (${res.verdict.name})."
        )
      }
      persistSmsLinkRecord(sender, body, res)
      postPhishingAlertNotification(sender, res)
    }
  }

  fun prepareReportFromLinkResult(result: SmsLinkAnalysisResult) {
    val state = _linkState.value
    val firstExpanded = result.urls.firstOrNull()?.expandedUrl.orEmpty()
    val riskName = when (result.verdict) {
      LinkVerdict.DANGEROUS -> RiskLevel.HIGH.name
      LinkVerdict.SUSPICIOUS -> RiskLevel.MEDIUM.name
      LinkVerdict.SAFE -> RiskLevel.LOW.name
    }
    _selectedReportRecord.value = AnalysisRecordEntity(
      timestampMillis = System.currentTimeMillis(),
      durationSeconds = 0,
      sourceType = "SMS_LINK",
      callerNumber = state.senderInput,
      aiProbability = 0.0,
      keywordScore = result.overallScore,
      overallScore = result.overallScore,
      riskLevel = riskName,
      voiceConfidenceLabel = "SMS / Link: ${result.category.displayName}",
      transcript = buildString {
        appendLine(state.messageInput)
        if (firstExpanded.isNotBlank()) {
          appendLine("Expanded URL: $firstExpanded")
        }
      }.trim(),
      matchedKeywordsCsv = result.matchedKeywords.joinToString("|"),
      senderId = state.senderInput,
      expandedUrl = firstExpanded
    )
  }

  private suspend fun persistSmsLinkRecord(
    sender: String,
    messageText: String,
    result: SmsLinkAnalysisResult
  ) {
    val riskName = when (result.verdict) {
      LinkVerdict.DANGEROUS -> RiskLevel.HIGH.name
      LinkVerdict.SUSPICIOUS -> RiskLevel.MEDIUM.name
      LinkVerdict.SAFE -> RiskLevel.LOW.name
    }
    val expanded = result.urls.firstOrNull()?.expandedUrl.orEmpty()
    historyDao.insert(
      AnalysisRecordEntity(
        timestampMillis = System.currentTimeMillis(),
        durationSeconds = 0,
        sourceType = "SMS_LINK",
        callerNumber = sender,
        aiProbability = 0.0,
        keywordScore = result.overallScore,
        overallScore = result.overallScore,
        riskLevel = riskName,
        voiceConfidenceLabel = "SMS / Link: ${result.category.displayName}",
        transcript = messageText.take(1000),
        matchedKeywordsCsv = result.matchedKeywords.joinToString("|"),
        senderId = sender,
        expandedUrl = expanded
      )
    )
  }

  private fun postPhishingAlertNotification(sender: String, result: SmsLinkAnalysisResult) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channelId = "voiceguard_phishing_alerts"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      nm.createNotificationChannel(
        NotificationChannel(
          channelId,
          "Phishing & Scam Link Alerts",
          NotificationManager.IMPORTANCE_HIGH
        )
      )
    }
    val openIntent = PendingIntent.getActivity(
      context,
      201,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val senderLabel = sender.ifBlank { "Unknown sender" }
    val notif = NotificationCompat.Builder(context, channelId)
      .setSmallIcon(android.R.drawable.ic_dialog_alert)
      .setContentTitle("VoiceGuard: ${result.verdict.name} (${result.category.displayName})")
      .setContentText("From $senderLabel — Do NOT tap links. Open VoiceGuard to inspect.")
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(openIntent)
      .build()
    nm.notify((System.currentTimeMillis() % 10_000).toInt() + 2000, notif)
  }

  fun startLiveSession() {
    sessionStartMillis = System.currentTimeMillis()
    latestAiProbability = null
    peakAiProbability = 0.0
    sessionSavedAudioFile = null
    scoreSmoother.reset()
    alertRateLimiter.reset()

    if (currentSettings.storeRecordings) {
      val dir = File(context.filesDir, "recordings").apply { mkdirs() }
      sessionSavedAudioFile = File(dir, "live_${sessionStartMillis}.pcm.wav")
    }

    _liveState.value = LiveResultUiState(
      isListening = true,
      sourceLabel = "Live Speakerphone Monitor",
      statusMessage = if (currentSettings.uploadToServer) {
        "Streaming 3s windows (1s hop)..."
      } else {
        "Streaming on-device only (upload OFF)..."
      },
      inferenceModeLabel = if (currentSettings.uploadToServer) "hybrid ready" else "on-device only",
      overallPercent = 0,
      voiceConfidenceLabel = "Waiting for first 3s speech window..."
    )

    speechManager.start(currentSettings.speechLanguage)
    ContextCompat.startForegroundService(context, LiveListenService.startIntent(context))
  }

  fun stopLiveSession() {
    if (!_liveState.value.isListening) return
    speechManager.stop()
    context.startService(LiveListenService.stopIntent(context))
    streamingDetector.close()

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
    streamingDetector.close()
  }

  fun analyzeAudioFile(uri: Uri, optionalNotesOrTranscript: String = "") {
    scope.launch {
      scoreSmoother.reset()
      _liveState.value = LiveResultUiState(
        isAnalyzingFile = true,
        sourceLabel = "Audio File Analysis",
        statusMessage = "Streaming audio file in memory (3s windows, 1s hop)...",
        overallPercent = 0,
        voiceConfidenceLabel = "Decoding audio..."
      )

      val doc = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
      val name = doc?.name ?: uri.lastPathSegment ?: "selected_audio"
      val size = doc?.length() ?: 0L
      val mod = doc?.lastModified() ?: System.currentTimeMillis()

      callRecordingAnalyzer.analyzeRecording(
        uri = uri,
        displayName = name,
        sizeBytes = size,
        lastModifiedMillis = mod,
        sourceType = "FILE_ANALYSIS",
        optionalTranscript = optionalNotesOrTranscript
      ).onSuccess { (record, verdict) ->
        latestAiProbability = verdict.score
        peakAiProbability = verdict.score
        _selectedReportRecord.value = record
        _selectedRecordingRecord.value = record
        _liveState.value = LiveResultUiState(
          isListening = false,
          isAnalyzingFile = false,
          sourceLabel = "Audio File Analysis",
          statusMessage = if (verdict.speechSeconds < 3) {
            "Analysis complete — less than 3s of clear speech detected."
          } else {
            "Analysis complete (${verdict.speechSeconds}s speech, channel ${verdict.selectedChannelIndex + 1}/${verdict.channelCount})."
          },
          chunksProcessed = verdict.speechSeconds,
          durationSeconds = record.durationSeconds,
          isSpeechDetected = verdict.speechSeconds > 0,
          inferenceModeLabel = if (verdict.isExperimental) "experimental" else "validated",
          riskLevel = verdict.riskLevel,
          overallPercent = verdict.scorePercent,
          voiceConfidenceLabel = verdict.label,
          keywordPercent = (record.keywordScore * 100).roundToInt().coerceIn(0, 99),
          transcript = optionalNotesOrTranscript,
          matchedKeywords = verdict.matchedKeywords,
          disclaimer = verdict.disclaimer
        )
      }.onFailure { err ->
        _liveState.update {
          it.copy(
            isAnalyzingFile = false,
            statusMessage = "File decoding failed.",
            errorBanner = err.message ?: "Corrupt or unreadable audio file."
          )
        }
      }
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
    val sampleProbs = listOf(0.24, 0.54, 0.78, 0.80, 0.82)
    val nextProb = sampleProbs[_liveState.value.chunksProcessed % sampleProbs.size]
    latestAiProbability = nextProb
    peakAiProbability = max(peakAiProbability, nextProb)
    val keywordResult = ScamKeywordDetector.analyze(_liveState.value.transcript)
    val combined = RiskScoreCombiner.combine(nextProb, keywordResult.score)
    val smoothed = scoreSmoother.update(combined.overallScore)
    _liveState.update {
      it.copy(
        chunksProcessed = it.chunksProcessed + 1,
        durationSeconds = it.durationSeconds + 1,
        isSpeechDetected = true,
        sustainedAlertActive = smoothed.alertActive,
        riskLevel = smoothed.riskLevel,
        overallPercent = smoothed.smoothedPercent,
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
      processedDao.deleteAll()
      File(context.filesDir, "recordings").deleteRecursively()
      File(context.cacheDir, "reports").deleteRecursively()
    }
  }

  fun clearAllAppData() {
    scope.launch {
      historyDao.deleteAll()
      processedDao.deleteAll()
      CallRecordingScheduler.cancelPeriodicScanning(context)
      File(context.filesDir, "recordings").deleteRecursively()
      File(context.cacheDir, "reports").deleteRecursively()
      preferences.resetPreferences()
      scoreSmoother.reset()
      _selectedReportRecord.value = null
      _selectedRecordingRecord.value = null
      _liveState.value = LiveResultUiState()
      _linkState.value = LinkCheckerUiState()
    }
  }

  suspend fun testBackendConnection(url: String): Result<String> =
    remoteDetector.checkHealth(url)

  suspend fun setServerUrl(url: String) = preferences.setServerUrl(url)
  suspend fun setStoreRecordings(enabled: Boolean) = preferences.setStoreRecordings(enabled)
  suspend fun setUploadToServer(enabled: Boolean) = preferences.setUploadToServer(enabled)
  suspend fun setConsentAccepted(accepted: Boolean) = preferences.setConsentAccepted(accepted)
  suspend fun setSpeechLanguage(language: String) = preferences.setSpeechLanguage(language)
  suspend fun setNotificationScanEnabled(enabled: Boolean) = preferences.setNotificationScanEnabled(enabled)
  suspend fun setSmsReceiverEnabled(enabled: Boolean) = preferences.setSmsReceiverEnabled(enabled)
  suspend fun setRequireHttpsOnly(enabled: Boolean) = preferences.setRequireHttpsOnly(enabled)
  suspend fun setCertPinSha256(pin: String) = preferences.setCertPinSha256(pin)
  suspend fun setWarnUnknownCallers(enabled: Boolean) = preferences.setWarnUnknownCallers(enabled)
  suspend fun setBlockHighRiskCalls(enabled: Boolean) = preferences.setBlockHighRiskCalls(enabled)
  suspend fun setHighRiskOverlayEnabled(enabled: Boolean) = preferences.setHighRiskOverlayEnabled(enabled)

  suspend fun setAutoAnalyzeRecordings(enabled: Boolean, consentAccepted: Boolean) {
    if (consentAccepted) {
      preferences.setRecordingsConsentAccepted(true)
    }
    preferences.setAutoAnalyzeRecordings(enabled)
  }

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
