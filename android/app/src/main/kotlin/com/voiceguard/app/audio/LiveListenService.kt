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
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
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
 * Foreground microphone service capturing 16 kHz mono PCM16 into a 3-second sliding window
 * (1-second hop) completely in memory on Dispatchers.IO. Handles read errors and audio focus loss.
 */
class LiveListenService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var recordingJob: Job? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var audioManager: AudioManager? = null

  private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
    val app = application as? VoiceGuardApp ?: return@OnAudioFocusChangeListener
    when (focusChange) {
      AudioManager.AUDIOFOCUS_LOSS,
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
        app.container.sessionCoordinator.onAudioFocusLost()
      }
      AudioManager.AUDIOFOCUS_GAIN -> {
        app.container.sessionCoordinator.onAudioFocusRestored()
      }
    }
  }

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

    requestAudioFocus()
    startSlidingWindowRecording()
    return START_STICKY
  }

  private fun requestAudioFocus() {
    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioManager = am
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        .setOnAudioFocusChangeListener(focusListener)
        .build()
      audioFocusRequest = req
      am.requestAudioFocus(req)
    } else {
      @Suppress("DEPRECATION")
      am.requestAudioFocus(
        focusListener,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
      )
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
    } else {
      @Suppress("DEPRECATION")
      am.abandonAudioFocus(focusListener)
    }
  }

  private fun startSlidingWindowRecording() {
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
      val slidingBuffer = SlidingWindowBuffer(
        windowSamples = WavEncoder.STREAM_WINDOW_SAMPLES,
        hopSamples = WavEncoder.STREAM_HOP_SAMPLES
      )
      var consecutiveReadErrors = 0

      try {
        recorder.startRecording()
        while (isActive) {
          val read = recorder.read(readBuffer, 0, readBuffer.size)
          if (read > 0) {
            consecutiveReadErrors = 0
            val slice = if (read == readBuffer.size) readBuffer else readBuffer.copyOfRange(0, read)
            slidingBuffer.append(slice) { windowPcm ->
              coordinator.onLivePcmWindowCaptured(windowPcm)
            }
          } else if (read < 0) {
            consecutiveReadErrors += 1
            if (consecutiveReadErrors >= 5) {
              coordinator.onAudioCaptureError("Microphone read failed (error code $read).")
              break
            }
          }
        }
      } catch (sec: SecurityException) {
        coordinator.onAudioCaptureError("Microphone permission revoked: ${sec.message}")
      } finally {
        slidingBuffer.reset()
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
      }
    }
  }

  override fun onDestroy() {
    recordingJob?.cancel()
    abandonAudioFocus()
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
      .setContentText("Streaming 3s speakerphone windows (1s hop) in memory")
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
