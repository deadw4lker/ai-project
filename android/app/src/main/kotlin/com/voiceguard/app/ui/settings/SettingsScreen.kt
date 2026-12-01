package com.voiceguard.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.data.prefs.UserSettings
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  settings: UserSettings,
  onSaveServerUrl: (String) -> Unit,
  onTestConnection: suspend (String) -> Result<String>,
  onToggleStoreRecordings: (Boolean) -> Unit,
  onToggleUploadToServer: (Boolean) -> Unit,
  onSelectLanguage: (String) -> Unit,
  onClearAllData: () -> Unit,
  modifier: Modifier = Modifier
) {
  val scope = rememberCoroutineScope()
  var urlInput by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
  var connectionStatus by remember { mutableStateOf<String?>(null) }
  var confirmClear by remember { mutableStateOf(false) }

  if (confirmClear) {
    AlertDialog(
      onDismissRequest = { confirmClear = false },
      title = { Text("Clear All VoiceGuard Data?") },
      text = {
        Text("This deletes all history records, any locally saved recordings, exported PDFs, and resets settings.")
      },
      confirmButton = {
        Button(
          onClick = {
            confirmClear = false
            onClearAllData()
            connectionStatus = "All local data cleared."
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
          Text("Clear Everything")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmClear = false }) {
          Text("Cancel")
        }
      }
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Backend Inference Server",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Use http://10.0.2.2:8000 for Android Emulator or http://<YOUR-PC-LAN-IP>:8000 on a physical phone.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it },
          label = { Text("FastAPI Server URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Button(
            onClick = {
              onSaveServerUrl(urlInput)
              connectionStatus = "Saved URL: ${urlInput.trim()}"
            },
            modifier = Modifier.weight(1f)
          ) {
            Text("Save URL")
          }
          OutlinedButton(
            onClick = {
              onSaveServerUrl(urlInput)
              scope.launch {
                connectionStatus = "Checking /health..."
                onTestConnection(urlInput)
                  .onSuccess { body -> connectionStatus = "Connected: $body" }
                  .onFailure { err -> connectionStatus = "Failed: ${err.message}" }
              }
            },
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null)
            Spacer(modifier = Modifier.size(6.dp))
            Text("Test")
          }
        }
        connectionStatus?.let { msg ->
          Text(
            text = msg,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
          )
        }
      }
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(
          text = "Privacy Controls",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Upload Audio Chunks to Server",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "Sends 5-second WAV chunks to your configured FastAPI backend for AI voice scoring. Turn off for keyword-only mode.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Switch(
            checked = settings.uploadToServer,
            onCheckedChange = onToggleUploadToServer
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Store Audio Recordings Locally",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "Off by default. Audio is processed strictly in memory unless you opt in here.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Switch(
            checked = settings.storeRecordings,
            onCheckedChange = onToggleStoreRecordings
          )
        }

        Text(
          text = "Speech Recognition Language",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("en-IN" to "English (IN)", "hi-IN" to "Hindi", "en-US" to "English (US)").forEach { (code, label) ->
            FilterChip(
              selected = settings.speechLanguage == code,
              onClick = { onSelectLanguage(code) },
              label = { Text(label) }
            )
          }
        }
      }
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
      ) {
        Icon(
          imageVector = Icons.Default.Gavel,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Call-Recording Consent Notice",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = "Call-recording and wiretapping laws vary across jurisdictions (one-party vs. two-party/all-party consent). " +
              "Before enabling Live Listen during a call, ensure you comply with applicable local laws and inform other participants where required.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    OutlinedButton(
      onClick = { confirmClear = true },
      modifier = Modifier.fillMaxWidth(),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
    ) {
      Icon(Icons.Default.DeleteForever, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Clear All Local Data & History")
    }
  }
}
