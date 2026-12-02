package com.voiceguard.app.recordings

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.voiceguard.app.MainActivity

/**
 * Notifications for the call-recordings folder watcher:
 * 1. Opt-in prompt when Auto-Analyze is OFF: "Analyze last call recording?"
 * 2. Completed verdict notification opening RecordingDetailsScreen.
 * 3. Permission-lost reminder if folder access was revoked.
 */
object RecordingNotifier {

  private const val CHANNEL_ID = "voiceguard_recordings"
  const val EXTRA_PROMPT_ANALYZE_URI = "voiceguard.extra.PROMPT_ANALYZE_URI"
  const val EXTRA_OPEN_RECORDING_ID = "voiceguard.extra.OPEN_RECORDING_ID"

  fun showAnalyzePromptNotification(
    context: Context,
    recordingUriString: String,
    fileName: String
  ) {
    if (!canPostNotifications(context)) return
    ensureChannel(context)

    val analyzeIntent = PendingIntent.getActivity(
      context,
      501,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        putExtra(EXTRA_PROMPT_ANALYZE_URI, recordingUriString)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle("Analyze last call recording?")
      .setContentText("New recording detected: $fileName. Tap to scan for AI voice patterns.")
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setAutoCancel(true)
      .setContentIntent(analyzeIntent)
      .addAction(android.R.drawable.ic_media_play, "Analyze", analyzeIntent)
      .build()

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.notify(5001, notification)
  }

  fun showResultNotification(
    context: Context,
    recordId: Long,
    fileName: String,
    verdict: RecordingVerdictAnalysisSummary
  ) {
    if (!canPostNotifications(context)) return
    ensureChannel(context)

    val openIntent = PendingIntent.getActivity(
      context,
      502,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        putExtra(EXTRA_OPEN_RECORDING_ID, recordId)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val prefix = if (verdict.isExperimental) "[Experimental] " else ""
    val priority = if (verdict.verdict == RecordingVerdict.LIKELY_AI) {
      NotificationCompat.PRIORITY_HIGH
    } else {
      NotificationCompat.PRIORITY_DEFAULT
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(
        if (verdict.verdict == RecordingVerdict.LIKELY_AI) android.R.drawable.ic_dialog_alert
        else android.R.drawable.ic_menu_info_details
      )
      .setContentTitle("${prefix}${verdict.label}")
      .setContentText("$fileName — ${verdict.topReason}")
      .setStyle(NotificationCompat.BigTextStyle().bigText("$fileName\n${verdict.topReason}\nAssessment only — not proof."))
      .setPriority(priority)
      .setAutoCancel(true)
      .setContentIntent(openIntent)
      .build()

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.notify(5002, notification)
  }

  fun showPermissionLostNotification(context: Context) {
    if (!canPostNotifications(context)) return
    ensureChannel(context)

    val openIntent = PendingIntent.getActivity(
      context,
      503,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_dialog_alert)
      .setContentTitle("Call recordings folder permission lost")
      .setContentText("Re-select your call recordings folder in VoiceGuard Settings to resume scanning.")
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setAutoCancel(true)
      .setContentIntent(openIntent)
      .build()

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.notify(5003, notification)
  }

  private fun canPostNotifications(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }

  private fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ID,
          "Call Recording Analysis",
          NotificationManager.IMPORTANCE_HIGH
        )
      )
    }
  }
}

data class RecordingVerdictAnalysisSummary(
  val verdict: RecordingVerdict,
  val label: String,
  val topReason: String,
  val isExperimental: Boolean
)
