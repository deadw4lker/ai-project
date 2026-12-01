package com.voiceguard.app

import android.app.Application
import com.voiceguard.app.audio.AudioFileDecoder
import com.voiceguard.app.audio.SpeechTranscriptionManager
import com.voiceguard.app.data.VoiceGuardSessionCoordinator
import com.voiceguard.app.data.local.VoiceGuardDatabase
import com.voiceguard.app.data.prefs.UserPreferencesRepository
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.detection.RemoteBackendDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val database: VoiceGuardDatabase = VoiceGuardDatabase.build(application)
  val preferences: UserPreferencesRepository = UserPreferencesRepository(application)

  @Volatile
  private var cachedServerUrl: String = UserSettings.DEFAULT_SERVER_URL

  init {
    appScope.launch {
      preferences.settings.collect { cachedServerUrl = it.serverUrl }
    }
  }

  val remoteDetector: RemoteBackendDetector = RemoteBackendDetector(
    serverUrlProvider = { cachedServerUrl }
  )

  val sessionCoordinator: VoiceGuardSessionCoordinator = VoiceGuardSessionCoordinator(
    context = application,
    historyDao = database.analysisHistoryDao(),
    preferences = preferences,
    remoteDetector = remoteDetector,
    fileDecoder = AudioFileDecoder(application),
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
