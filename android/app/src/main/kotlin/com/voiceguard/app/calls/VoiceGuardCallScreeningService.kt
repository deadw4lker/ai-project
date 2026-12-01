package com.voiceguard.app.calls

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.voiceguard.app.VoiceGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * CallScreeningService (Android 10+ / API 29+) that evaluates incoming callers fast
 * on Dispatchers.IO without READ_CALL_LOG. Calls are allowed by default unless the user
 * explicitly enabled High-risk call silencing in Settings.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class VoiceGuardCallScreeningService : CallScreeningService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onScreenCall(callDetails: Call.Details) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
      callDetails.callDirection != Call.Details.DIRECTION_INCOMING
    ) {
      respondAllow(callDetails)
      return
    }

    val rawNumber = callDetails.handle?.schemeSpecificPart.orEmpty()
    val stirShakenStatus: Int? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      callDetails.callerNumberVerificationStatus
    } else {
      null
    }

    val app = applicationContext as? VoiceGuardApp
    if (app == null) {
      respondAllow(callDetails)
      return
    }

    serviceScope.launch {
      // Respect CallScreeningService's tight ring-time budget (~2s max)
      val assessment = withTimeoutOrNull(1800L) {
        app.container.sessionCoordinator.evaluateIncomingCall(
          rawNumber = rawNumber,
          stirShakenStatus = stirShakenStatus
        )
      }

      val decision = assessment?.decision ?: ScreeningDecision(
        allowCall = true,
        silenceCall = false,
        rejectCall = false
      )
      val response = CallResponse.Builder()
        .setDisallowCall(!decision.allowCall)
        .setRejectCall(decision.rejectCall)
        .setSilenceCall(decision.silenceCall)
        .setSkipCallLog(false)
        .setSkipNotification(false)
        .build()

      respondToCall(callDetails, response)
    }
  }

  private fun respondAllow(callDetails: Call.Details) {
    respondToCall(
      callDetails,
      CallResponse.Builder()
        .setDisallowCall(false)
        .setRejectCall(false)
        .setSilenceCall(false)
        .setSkipCallLog(false)
        .setSkipNotification(false)
        .build()
    )
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }
}
