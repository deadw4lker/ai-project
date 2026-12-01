package com.voiceguard.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.voiceguard.app.VoiceGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Non-Play ('sideload' flavor) SMS broadcast receiver.
 * Active only when user explicitly opts in and grants RECEIVE_SMS.
 */
class SideloadSmsReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
    val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
    if (messages.isEmpty()) return

    val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
    val body = messages.joinToString("") { it.messageBody.orEmpty() }.trim()
    if (body.isBlank()) return

    val pendingResult = goAsync()
    val app = context.applicationContext as? VoiceGuardApp
    CoroutineScope(Dispatchers.Default).launch {
      try {
        app?.container?.sessionCoordinator?.onIncomingSmsOrNotification(
          sender = sender,
          body = body,
          source = "SMS_BROADCAST"
        )
      } finally {
        pendingResult.finish()
      }
    }
  }
}
