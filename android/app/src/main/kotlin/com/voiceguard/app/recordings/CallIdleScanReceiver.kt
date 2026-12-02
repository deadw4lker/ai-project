package com.voiceguard.app.recordings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import com.voiceguard.app.VoiceGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Triggers a one-time WorkManager folder scan shortly after a call ends (CALL_STATE_IDLE),
 * if the user has selected a call-recordings folder.
 */
class CallIdleScanReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
    if (state != TelephonyManager.EXTRA_STATE_IDLE) return

    val pendingResult = goAsync()
    val app = context.applicationContext as? VoiceGuardApp
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val folderUri = app?.container?.preferences?.settings?.first()?.recordingsFolderUri.orEmpty()
        if (folderUri.isNotBlank()) {
          // Delay 3 seconds so dialer finishes writing before WorkManager checks stability
          CallRecordingScheduler.triggerOneTimeScan(context, delaySeconds = 3L)
        }
      } finally {
        pendingResult.finish()
      }
    }
  }
}
