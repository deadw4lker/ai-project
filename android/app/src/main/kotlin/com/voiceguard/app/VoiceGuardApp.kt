package com.voiceguard.app

import android.app.Application
import com.voiceguard.app.audio.AdaptiveSpeechVad
import com.voiceguard.app.audio.AudioFileDecoder
import com.voiceguard.app.audio.SpeechTranscriptionManager
import com.voiceguard.app.calls.AndroidContactsLookupProvider
import com.voiceguard.app.calls.RemoteCallerReputationClient
import com.voiceguard.app.data.VoiceGuardSessionCoordinator
import com.voiceguard.app.data.local.VoiceGuardDatabase
import com.voiceguard.app.data.prefs.UserPreferencesRepository
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.detection.HybridDetector
import com.voiceguard.app.detection.LocalStubDetector
import com.voiceguard.app.detection.RemoteBackendDetector
import com.voiceguard.app.detection.WebSocketBackendDetector
import com.voiceguard.app.recordings.CallRecordingAnalyzer
import com.voiceguard.app.recordings.CallRecordingScheduler
import com.voiceguard.app.security.SecurityUtils
import com.voiceguard.app.sms.RemoteUrlAnalyzerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val database: VoiceGuardDatabase = VoiceGuardDatabase.build(application)
  val preferences: UserPreferencesRepository = UserPreferencesRepository(application)

  @Volatile
  private var cachedSettings: UserSettings = UserSettings()

  init {
    appScope.launch {
      preferences.settings.collect { cachedSettings = it }
    }
    appScope.launch {
      val initial = preferences.settings.first()
      if (initial.recordingsFolderUri.isNotBlank()) {
        CallRecordingScheduler.ensurePeriodicScanning(application)
      }
    }
  }

  val remoteDetector: RemoteBackendDetector = RemoteBackendDetector(
    serverUrlProvider = { cachedSettings.serverUrl },
    requireHttpsProvider = { cachedSettings.requireHttpsOnly },
    certPinProvider = { cachedSettings.certPinSha256 }
  )

  val streamingDetector: WebSocketBackendDetector = WebSocketBackendDetector(
    serverUrlProvider = { cachedSettings.serverUrl },
    requireHttpsProvider = { cachedSettings.requireHttpsOnly },
    certPinProvider = { cachedSettings.certPinSha256 },
    httpFallback = remoteDetector
  )

  val hybridDetector: HybridDetector = HybridDetector(
    localDetector = LocalStubDetector(),
    remoteDetector = streamingDetector,
    uploadEnabledProvider = { cachedSettings.uploadToServer },
    networkAvailableProvider = { SecurityUtils.isNetworkAvailable(application) }
  )

  val vad = AdaptiveSpeechVad()
  val fileDecoder = AudioFileDecoder(application)

  val callRecordingAnalyzer = CallRecordingAnalyzer(
    fileDecoder = fileDecoder,
    vad = vad,
    hybridDetector = hybridDetector,
    historyDao = database.analysisHistoryDao(),
    processedDao = database.processedRecordingDao()
  )

  val remoteUrlClient: RemoteUrlAnalyzerClient = RemoteUrlAnalyzerClient(
    serverUrlProvider = { cachedSettings.serverUrl },
    requireHttpsProvider = { cachedSettings.requireHttpsOnly },
    certPinProvider = { cachedSettings.certPinSha256 }
  )

  val remoteCallerReputationClient: RemoteCallerReputationClient = RemoteCallerReputationClient(
    serverUrlProvider = { cachedSettings.serverUrl },
    requireHttpsProvider = { cachedSettings.requireHttpsOnly }
  )

  val contactsLookupProvider = AndroidContactsLookupProvider(application)

  val sessionCoordinator: VoiceGuardSessionCoordinator = VoiceGuardSessionCoordinator(
    context = application,
    historyDao = database.analysisHistoryDao(),
    processedDao = database.processedRecordingDao(),
    preferences = preferences,
    remoteDetector = remoteDetector,
    hybridDetector = hybridDetector,
    streamingDetector = streamingDetector,
    vad = vad,
    callRecordingAnalyzer = callRecordingAnalyzer,
    remoteUrlClient = remoteUrlClient,
    remoteCallerReputationClient = remoteCallerReputationClient,
    contactsLookupProvider = contactsLookupProvider,
    fileDecoder = fileDecoder,
    speechManager = SpeechTranscriptionManager(application)
  )
}

class VoiceGuardApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}
