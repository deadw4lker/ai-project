package com.voiceguard.app.sms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.voiceguard.app.VoiceGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Optional special-access NotificationListenerService.
 * Only inspects notifications in memory when the user explicitly opts in via Permissions & Data.
 * Never opens links automatically.
 */
class VoiceGuardNotificationListenerService : NotificationListenerService() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn == null) return
    if (sbn.packageName == packageName) return

    val extras = sbn.notification?.extras ?: return
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
      ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    if (text.isBlank()) return

    val app = applicationContext as? VoiceGuardApp ?: return
    scope.launch {
      app.container.sessionCoordinator.onIncomingSmsOrNotification(
        sender = title,
        body = text,
        source = "NOTIFICATION_LISTENER"
      )
    }
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}
