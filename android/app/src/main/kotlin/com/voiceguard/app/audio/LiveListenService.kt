package com.voiceguard.app.audio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.voiceguard.app.MainActivity
import com.voiceguard.app.R
import com.voiceguard.app.VoiceGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground microphone service that records speakerphone audio in 5-second rolling
 * 16 kHz mono WAV chunks completely in memory.
 */
class LiveListenService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var recordingJob: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      stopSelf()
      return START_NOT_STICKY
    }

    ensureNotificationChannel()
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    startChunkedRecording()
    return START_STICKY
  }

  private fun startChunkedRecording() {
    if (recordingJob?.isActive == true) return
    val app = application as VoiceGuardApp
    val coordinator = app.container.sessionCoordinator

    recordingJob = serviceScope.launch {
      val minBufBytes = AudioRecord.getMinBufferSize(
        WavEncoder.SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
      ).coerceAtLeast(WavEncoder.SAMPLE_RATE_HZ * 2)

      val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        WavEncoder.SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        minBufBytes * 2
      )

      if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        coordinator.onAudioCaptureError("Unable to initialize microphone AudioRecord.")
        recorder.release()
        stopSelf()
        return@launch
      }

      val readBuffer = ShortArray(2048)
      val chunkBuffer = ShortArray(WavEncoder.CHUNK_SAMPLE_COUNT)
      var chunkOffset = 0

      try {
        recorder.startRecording()
        while (isActive) {
          val read = recorder.read(readBuffer, 0, readBuffer.size)
          if (read > 0) {
            var srcOffset = 0
            while (srcOffset < read) {
              val remainingInChunk = chunkBuffer.size - chunkOffset
              val toCopy = minOf(remainingInChunk, read - srcOffset)
              readBuffer.copyInto(
                destination = chunkBuffer,
                destinationOffset = chunkOffset,
                startIndex = srcOffset,
                endIndex = srcOffset + toCopy
              )
              chunkOffset += toCopy
              srcOffset += toCopy

              if (chunkOffset >= chunkBuffer.size) {
                val wavBytes = WavEncoder.encodePcm16MonoWav(chunkBuffer, WavEncoder.SAMPLE_RATE_HZ)
                chunkOffset = 0
                coordinator.onLiveWavChunkCaptured(wavBytes)
              }
            }
          }
        }
      } finally {
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
      }
    }
  }

  override fun onDestroy() {
    recordingJob?.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.live_listen_channel_name),
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = getString(R.string.live_listen_channel_description)
      }
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openAppIntent = PendingIntent.getActivity(
      this,
      1,
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val stopIntent = PendingIntent.getService(
      this,
      2,
      Intent(this, LiveListenService::class.java).apply { action = ACTION_STOP },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setContentTitle("VoiceGuard Live Listen Active")
      .setContentText("Analyzing 5-second speakerphone audio chunks in memory")
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setOngoing(true)
      .setContentIntent(openAppIntent)
      .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "voiceguard_live_listen"
    const val NOTIFICATION_ID = 1001
    const val ACTION_START = "com.voiceguard.app.action.START_LISTEN"
    const val ACTION_STOP = "com.voiceguard.app.action.STOP_LISTEN"

    fun startIntent(context: Context): Intent =
      Intent(context, LiveListenService::class.java).apply { action = ACTION_START }

    fun stopIntent(context: Context): Intent =
      Intent(context, LiveListenService::class.java).apply { action = ACTION_STOP }
  }
}
