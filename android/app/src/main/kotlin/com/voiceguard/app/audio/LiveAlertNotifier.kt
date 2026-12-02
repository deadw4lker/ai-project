package com.voiceguard.app.audio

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
 * Posts rate-limited heads-up notifications + vibration when EMA-smoothed
 * streaming risk remains High for ~3 seconds.
 */
object LiveAlertNotifier {

  private const val CHANNEL_ID = "voiceguard_live_high_risk"
  private const val NOTIFICATION_ID = 4001

  fun showSustainedHighRiskAlert(
    context: Context,
    overallPercent: Int,
    voiceLabel: String
  ) {
    vibrate(context)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      return
    }

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      nm.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ID,
          "Sustained High-Risk Voice Alerts",
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = "Alerts when smoothed live call risk stays High for 3+ seconds."
          enableVibration(true)
        }
      )
    }

    val openIntent = PendingIntent.getActivity(
      context,
      401,
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_dialog_alert)
      .setContentTitle("High Scam / AI Voice Risk (${overallPercent.coerceIn(0, 99)}%)")
      .setContentText("$voiceLabel — Never share OTP, PIN, or transfer money urgently.")
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(openIntent)
      .build()

    nm.notify(NOTIFICATION_ID, notification)
  }

  private fun vibrate(context: Context) {
    runCatching {
      val pattern = longArrayOf(0, 200, 100, 240)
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
