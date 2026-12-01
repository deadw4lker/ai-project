package com.voiceguard.app.ui.recordings

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun RecordingAutoAnalyzeConsentDialog(
  uploadToServerEnabled: Boolean,
  onAccept: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Enable Auto-Analyze Call Recordings?") },
    text = {
      val uploadLine = if (uploadToServerEnabled) {
        "• Server Upload is ON: uncertain speech windows may be sent to your configured VoiceGuard server."
      } else {
        "• Server Upload is OFF: analysis runs strictly on-device only."
      }
      Text(
        "When enabled, VoiceGuard periodically scans your selected call-recordings folder via Android's Storage Access Framework.\n\n" +
          "• Audio is decoded in memory in 3s windows and is NEVER copied or stored by VoiceGuard.\n" +
          "$uploadLine\n" +
          "• Only the verdict summary is saved in local History.\n\n" +
          "Consent Notice: Ensure you comply with local call-recording consent laws. Results are experimental estimates, not proof."
      )
    },
    confirmButton = {
      Button(onClick = onAccept) {
        Text("Enable Auto-Analyze")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Keep Manual Prompt")
      }
    }
  )
}
