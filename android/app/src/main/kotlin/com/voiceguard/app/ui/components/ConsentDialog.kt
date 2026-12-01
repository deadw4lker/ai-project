package com.voiceguard.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun LiveListenConsentDialog(
  uploadToServerEnabled: Boolean,
  storeRecordingsEnabled: Boolean,
  onAccept: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Before You Start Live Listen") },
    text = {
      val uploadNote = if (uploadToServerEnabled) {
        "• 5-second mono WAV chunks are sent to your configured VoiceGuard server for AI voice scoring."
      } else {
        "• Server upload is OFF in Settings: only on-device scam keyword detection will run."
      }
      val storageNote = if (storeRecordingsEnabled) {
        "• Recording storage is ON: audio chunks will be saved locally on your device."
      } else {
        "• Audio is processed in memory only and is NOT saved to disk."
      }
      Text(
        "VoiceGuard listens via your microphone while your call is on speakerphone.\n\n" +
          "$uploadNote\n" +
          "$storageNote\n\n" +
          "Call-Recording Notice: Laws vary by jurisdiction (one-party vs. two-party/all-party consent). " +
          "Ensure you have the required consent before recording or analyzing a call."
      )
    },
    confirmButton = {
      Button(onClick = onAccept) {
        Text("I Understand & Consent")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}
