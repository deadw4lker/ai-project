package com.voiceguard.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.voiceguard.app.calls.CallWarningNotifier
import com.voiceguard.app.recordings.RecordingNotifier
import com.voiceguard.app.ui.components.AppOpenAnimation
import com.voiceguard.app.ui.theme.VoiceGuardTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleIncomingIntent(intent)

    enableEdgeToEdge()
    setContent {
      VoiceGuardTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            MainNavigation()
            AppOpenAnimation()
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    if (intent == null) return
    val app = application as? VoiceGuardApp ?: return
    val coordinator = app.container.sessionCoordinator

    if (intent.getBooleanExtra(CallWarningNotifier.EXTRA_START_LIVE_LISTEN_FLOW, false)) {
      coordinator.onTriggerLiveListenFlowFromNotification()
      return
    }

    val promptUriStr = intent.getStringExtra(RecordingNotifier.EXTRA_PROMPT_ANALYZE_URI)
    if (!promptUriStr.isNullOrBlank()) {
      runCatching { Uri.parse(promptUriStr) }.getOrNull()?.let { uri ->
        coordinator.analyzeRecordingUriExplicitly(uri, sourceType = "AUTO_RECORDING")
      }
      return
    }

    val openRecordingId = intent.getLongExtra(RecordingNotifier.EXTRA_OPEN_RECORDING_ID, -1L)
    if (openRecordingId > 0L) {
      coordinator.openRecordingById(openRecordingId)
      return
    }

    if (intent.action == Intent.ACTION_SEND) {
      val mime = intent.type.orEmpty()
      if (mime.startsWith("audio/")) {
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
          @Suppress("DEPRECATION")
          intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        if (streamUri != null) {
          coordinator.analyzeRecordingUriExplicitly(streamUri, sourceType = "SHARED_RECORDING")
        }
        return
      }

      val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
      val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
      if (sharedText.isNotBlank()) {
        coordinator.onSharedTextReceived(sharedText, subject)
      }
    }
  }
}
