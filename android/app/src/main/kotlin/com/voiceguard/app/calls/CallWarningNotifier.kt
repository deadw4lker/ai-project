package com.voiceguard.app.calls

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.voiceguard.app.MainActivity

/**
 * Posts high-priority heads-up call warnings + vibration with a "Start Live Listen"
 * action that routes through MainActivity's existing consent + mic rationale flow.
 */
object CallWarningNotifier {

  const val CHANNEL_ID = "voiceguard_call_warnings"
  const val EXTRA_START_LIVE_LISTEN_FLOW = "voiceguard.extra.START_LIVE_LISTEN_FLOW"
  private const val NOTIFICATION_ID = 3001

  fun showWarning(context: Context, assessment: PreAnswerAssessment) {
    if (assessment.level == CallRiskLevel.SAFE) return

    vibrateAlert(context, isHighRisk = assessment.level == CallRiskLevel.HIGH)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      return
    }

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "Incoming Call Scam Warnings",
        NotificationManager.IMPORTANCE_HIGH
      ).apply {
        description = "Heads-up alerts when an incoming call is from an unknown or reported number."
        enableVibration(true)
      }
      nm.createNotificationChannel(channel)
    }

    val openIntent = PendingIntent.getActivity(
      context,
      301,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    // Routes through consent + mic rationale flow; NEVER starts the microphone silently.
    val liveListenFlowIntent = PendingIntent.getActivity(
      context,
      302,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        putExtra(EXTRA_START_LIVE_LISTEN_FLOW, true)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_dialog_alert)
      .setContentTitle(assessment.title)
      .setContentText(assessment.message)
      .setStyle(NotificationCompat.BigTextStyle().bigText(assessment.message))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setAutoCancel(true)
      .setContentIntent(openIntent)
      .addAction(
        android.R.drawable.ic_btn_speak_now,
        "Start Live Listen",
        liveListenFlowIntent
      )
      .build()

    nm.notify(NOTIFICATION_ID, notification)
  }

  private fun vibrateAlert(context: Context, isHighRisk: Boolean) {
    runCatching {
      val pattern = if (isHighRisk) longArrayOf(0, 220, 120, 220) else longArrayOf(0, 140)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
      } else {
        @Suppress("DEPRECATION")
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
          @Suppress("DEPRECATION")
          v.vibrate(pattern, -1)
        }
      }
    }
  }
}
