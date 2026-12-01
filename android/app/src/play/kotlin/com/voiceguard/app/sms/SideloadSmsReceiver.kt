package com.voiceguard.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Play-compliant stub: RECEIVE_SMS is excluded from the 'play' build flavor.
 */
class SideloadSmsReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) = Unit
}
