package com.voiceguard.app.ui.permissions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.permissions.PermissionRationaleSpec

@Composable
fun PermissionRationaleDialog(
  spec: PermissionRationaleSpec,
  onContinue: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(spec.title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Why it is needed",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
        Text(text = spec.whyNeeded, style = MaterialTheme.typography.bodySmall)

        Text(
          text = "How data is handled",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
        Text(text = spec.dataHandled, style = MaterialTheme.typography.bodySmall)

        Text(
          text = "Optional / Reduced Mode",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
        Text(text = spec.reducedModeNote, style = MaterialTheme.typography.bodySmall)

        spec.playPolicyNote?.let { note ->
          Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
          )
        }
      }
    },
    confirmButton = {
      Button(onClick = onContinue) {
        Text("Continue")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Not Now")
      }
    }
  )
}
