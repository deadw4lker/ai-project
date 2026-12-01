package com.voiceguard.app.recordings

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object CallRecordingScheduler {

  private const val PERIODIC_WORK_NAME = "voiceguard_recordings_periodic_scan"
  private const val ONETIME_WORK_NAME = "voiceguard_recordings_immediate_scan"

  fun ensurePeriodicScanning(context: Context) {
    val request = PeriodicWorkRequestBuilder<CallRecordingScanWorker>(15, TimeUnit.MINUTES)
      .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
      PERIODIC_WORK_NAME,
      ExistingPeriodicWorkPolicy.KEEP,
      request
    )
  }

  fun cancelPeriodicScanning(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
  }

  fun triggerOneTimeScan(context: Context, delaySeconds: Long = 0L) {
    val builder = OneTimeWorkRequestBuilder<CallRecordingScanWorker>()
    if (delaySeconds > 0L) {
      builder.setInitialDelay(delaySeconds, TimeUnit.SECONDS)
    }
    WorkManager.getInstance(context).enqueueUniqueWork(
      ONETIME_WORK_NAME,
      ExistingWorkPolicy.REPLACE,
      builder.build()
    )
  }
}
