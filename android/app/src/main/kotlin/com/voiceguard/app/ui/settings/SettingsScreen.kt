package com.voiceguard.app.ui.settings

import android.net.Uri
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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.security.SecurityUtils
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.recordings.RecordingAutoAnalyzeConsentDialog
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  settings: UserSettings,
  onSaveServerUrl: (String) -> Unit,
  onTestConnection: suspend (String) -> Result<String>,
  onToggleStoreRecordings: (Boolean) -> Unit,
  onToggleUploadToServer: (Boolean) -> Unit,
  onToggleBlockHighRiskCalls: (Boolean) -> Unit,
  onToggleRequireHttps: (Boolean) -> Unit,
  onSaveCertPin: (String) -> Unit,
  onSelectLanguage: (String) -> Unit,
  onPickRecordingsFolder: () -> Unit,
  onScanRecordingsNow: () -> Unit,
  onToggleAutoAnalyzeRecordings: (Boolean, Boolean) -> Unit,
  onOpenPermissionsData: () -> Unit,
  onClearAllData: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var urlInput by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
  var pinInput by remember(settings.certPinSha256) { mutableStateOf(settings.certPinSha256) }
  var connectionStatus by remember { mutableStateOf<String?>(null) }
  var confirmClear by remember { mutableStateOf(false) }
  var showAutoAnalyzeConsent by remember { mutableStateOf(false) }

  val hasFolderGrant = remember(settings.recordingsFolderUri) {
    if (settings.recordingsFolderUri.isBlank()) {
      false
    } else {
      val parsed = runCatching { Uri.parse(settings.recordingsFolderUri) }.getOrNull()
      parsed != null && context.contentResolver.persistedUriPermissions.any {
        it.uri == parsed && it.isReadPermission
      }
    }
  }

  if (showAutoAnalyzeConsent) {
    RecordingAutoAnalyzeConsentDialog(
      uploadToServerEnabled = settings.uploadToServer,
      onAccept = {
        showAutoAnalyzeConsent = false
        onToggleAutoAnalyzeRecordings(true, true)
      },
      onDismiss = { showAutoAnalyzeConsent = false }
    )
  }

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
    // Call Recordings Folder Watcher Card
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Call Recordings Folder (SAF)",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = when {
            settings.recordingsFolderUri.isBlank() -> "No folder selected (uses Android folder picker — no broad storage permission)."
            !hasFolderGrant -> "Permission lost for previous folder — please re-select your call recordings folder."
            else -> "Selected folder: ${Uri.parse(settings.recordingsFolderUri).lastPathSegment ?: settings.recordingsFolderUri}"
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (settings.recordingsFolderUri.isNotBlank() && !hasFolderGrant) {
            MaterialTheme.colorScheme.error
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          }
        )

        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Text("Where brands store call recordings:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text("• Samsung: Internal storage / Recordings / Call", style = MaterialTheme.typography.bodySmall)
            Text("• Xiaomi / MIUI: MIUI / sound_recorder / call_rec", style = MaterialTheme.typography.bodySmall)
            Text("• Oppo / Realme / OnePlus: Music / Recordings / Call Recordings", style = MaterialTheme.typography.bodySmall)
            Text("• Google Pixel: Recordings are stored privately; use Share → VoiceGuard on any recording.", style = MaterialTheme.typography.bodySmall)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Button(
            onClick = onPickRecordingsFolder,
            modifier = Modifier
              .weight(1f)
              .pressBounce()
          ) {
            Icon(Icons.Default.FolderOpen, contentDescription = null)
            Spacer(modifier = Modifier.size(6.dp))
            Text(if (hasFolderGrant) "Change Folder" else "Select Folder")
          }
          OutlinedButton(
            onClick = onScanRecordingsNow,
            enabled = hasFolderGrant,
            modifier = Modifier
              .weight(1f)
              .pressBounce(enabled = hasFolderGrant)
          ) {
            Text("Scan Now")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Auto-analyze new call recordings",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "Default OFF: posts \"Analyze last call recording?\" notification and waits for your tap.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Switch(
            checked = settings.autoAnalyzeRecordings,
            onCheckedChange = { wantEnable ->
              if (wantEnable && !settings.recordingsConsentAccepted) {
                showAutoAnalyzeConsent = true
              } else {
                onToggleAutoAnalyzeRecordings(wantEnable, settings.recordingsConsentAccepted)
              }
            }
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Backend Inference & Link Server",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Use https:// in production. For local dev: http://10.0.2.2:8000 (Emulator) or http://<LAN-IP>:8000 (Phone).",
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
        if (!urlInput.trim().startsWith("https://", ignoreCase = true) &&
          !SecurityUtils.isLocalDevHost(urlInput)
        ) {
          Text(
            text = "Warning: Non-HTTPS URL outside local network. Enable HTTPS for production servers.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Button(
            onClick = {
              onSaveServerUrl(urlInput)
              connectionStatus = "Saved URL: ${urlInput.trim()}"
            },
            modifier = Modifier
              .weight(1f)
              .pressBounce()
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
            modifier = Modifier
              .weight(1f)
              .pressBounce()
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

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Enforce HTTPS Only", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text("Blocks non-HTTPS backend URLs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(checked = settings.requireHttpsOnly, onCheckedChange = onToggleRequireHttps)
        }

        OutlinedTextField(
          value = pinInput,
          onValueChange = {
            pinInput = it
            onSaveCertPin(it)
          },
          label = { Text("Optional TLS Cert Pin (sha256/...)") },
          placeholder = { Text("sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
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
          text = "Call Screening & Privacy Controls",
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
              text = "Silence High-Risk Calls (Default OFF)",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "By default VoiceGuard ONLY warns and never blocks, silences, or rejects calls.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Switch(
            checked = settings.blockHighRiskCalls,
            onCheckedChange = onToggleBlockHighRiskCalls
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Upload Audio / URLs / Salted Hashes",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "Turn OFF for strict on-device processing only.",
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
              text = "Off by default. Audio stays in memory unless you opt in.",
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

        OutlinedButton(
          onClick = onOpenPermissionsData,
          modifier = Modifier
            .fillMaxWidth()
            .pressBounce()
        ) {
          Icon(Icons.Default.Security, contentDescription = null)
          Spacer(modifier = Modifier.size(8.dp))
          Text("Open Permissions & Data Screen")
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
              "Before enabling Live Listen or recording analysis, ensure you comply with applicable local laws.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    OutlinedButton(
      onClick = { confirmClear = true },
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce(),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
    ) {
      Icon(Icons.Default.DeleteForever, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Clear All Local Data & History")
    }
  }
}
