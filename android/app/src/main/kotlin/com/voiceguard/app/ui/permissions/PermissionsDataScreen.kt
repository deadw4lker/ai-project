package com.voiceguard.app.ui.permissions

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.voiceguard.app.BuildConfig
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.permissions.PermissionKind
import com.voiceguard.app.permissions.PermissionRationaleSpec
import com.voiceguard.app.permissions.PermissionSpecs
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskLowContainer
import com.voiceguard.app.ui.theme.RiskMediumColor
import com.voiceguard.app.ui.theme.RiskMediumContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PermissionsDataScreen(
  settings: UserSettings,
  onRequestRuntimePermissions: (Array<String>) -> Unit,
  onRequestCallScreeningRole: () -> Unit,
  onToggleWarnUnknownCallers: (Boolean) -> Unit,
  onToggleHighRiskOverlay: (Boolean) -> Unit,
  onToggleNotificationScan: (Boolean) -> Unit,
  onToggleDirectSmsScan: (Boolean) -> Unit,
  onToggleUploadToServer: (Boolean) -> Unit,
  onToggleStoreRecordings: (Boolean) -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var refreshTick by remember { mutableIntStateOf(0) }
  var pendingRationale by remember { mutableStateOf<PermissionRationaleSpec?>(null) }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        refreshTick++
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val micGranted = remember(refreshTick) { PermissionSpecs.isMicrophoneGranted(context) }
  val notifGranted = remember(refreshTick) { PermissionSpecs.isNotificationsGranted(context) }
  val callRoleHeld = remember(refreshTick) { PermissionSpecs.isCallScreeningRoleHeld(context) }
  val contactsGranted = remember(refreshTick) { PermissionSpecs.isContactsGranted(context) }
  val overlayGranted = remember(refreshTick) { PermissionSpecs.isOverlayGranted(context) }
  val notifListenerEnabled = remember(refreshTick) { PermissionSpecs.isNotificationListenerEnabled(context) }
  val smsGranted = remember(refreshTick) { PermissionSpecs.isDirectSmsGranted(context) }

  pendingRationale?.let { spec ->
    PermissionRationaleDialog(
      spec = spec,
      onContinue = {
        pendingRationale = null
        when (spec.kind) {
          PermissionKind.MICROPHONE ->
            onRequestRuntimePermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
          PermissionKind.NOTIFICATIONS -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              onRequestRuntimePermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
          }
          PermissionKind.CALL_SCREENING_ROLE -> onRequestCallScreeningRole()
          PermissionKind.CONTACTS -> {
            onToggleWarnUnknownCallers(true)
            onRequestRuntimePermissions(arrayOf(Manifest.permission.READ_CONTACTS))
          }
          PermissionKind.OVERLAY -> {
            if (BuildConfig.ALLOW_HIGH_RISK_OVERLAY) {
              context.startActivity(PermissionSpecs.overlaySettingsIntent(context))
            }
          }
          PermissionKind.NOTIFICATION_LISTENER -> {
            context.startActivity(PermissionSpecs.notificationListenerSettingsIntent())
          }
          PermissionKind.DIRECT_SMS -> {
            if (BuildConfig.ALLOW_DIRECT_SMS_RECEIVER) {
              onRequestRuntimePermissions(arrayOf(Manifest.permission.RECEIVE_SMS))
            }
          }
        }
      },
      onDismiss = { pendingRationale = null }
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
      ) {
        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Permissions & Data Transparency (DPDP Act)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Every permission is optional. Revoke anytime; VoiceGuard continues in graceful reduced mode. Flavor: ${BuildConfig.DISTRIBUTION_CHANNEL}.",
            style = MaterialTheme.typography.bodySmall
          )
          if (settings.dpdpConsentTimestampMillis > 0L) {
            val formatted = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
              .format(Date(settings.dpdpConsentTimestampMillis))
            Text(
              text = "Last consent acknowledged: $formatted",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary
            )
          }
        }
      }
    }

    // Phase 2 Row 1: Call Screening Role
    PermissionStatusCard(
      spec = PermissionSpecs.callScreeningRole,
      isGranted = callRoleHeld,
      statusOverride = when {
        !PermissionSpecs.isCallScreeningSupported() -> "Android 10+ Required"
        callRoleHeld -> "Active"
        else -> "Not Set"
      },
      actionLabel = if (callRoleHeld) "Manage / Revoke in Default Apps" else "Enable Call Screening Role",
      actionEnabled = PermissionSpecs.isCallScreeningSupported(),
      onAction = {
        if (callRoleHeld) {
          context.startActivity(PermissionSpecs.defaultAppsSettingsIntent())
        } else {
          pendingRationale = PermissionSpecs.callScreeningRole
        }
      }
    )

    // Phase 2 Row 2: Contacts (Local-only unknown caller check)
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = PermissionSpecs.contacts.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
          )
          StatusBadge(granted = contactsGranted, grantedText = "Granted", missingText = "Optional / Off")
        }
        Text(text = PermissionSpecs.contacts.whyNeeded, style = MaterialTheme.typography.bodySmall)
        Text(
          text = PermissionSpecs.contacts.dataHandled,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium
        )
        Text(
          text = PermissionSpecs.contacts.reducedModeNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Warn me about unknown callers", style = MaterialTheme.typography.bodySmall)
          Switch(
            checked = settings.warnUnknownCallers,
            onCheckedChange = { enable ->
              if (enable && !contactsGranted) {
                pendingRationale = PermissionSpecs.contacts
              } else {
                onToggleWarnUnknownCallers(enable)
              }
            }
          )
        }
        OutlinedButton(
          onClick = {
            if (contactsGranted) openAppSystemSettings(context)
            else pendingRationale = PermissionSpecs.contacts
          },
          modifier = Modifier
            .fillMaxWidth()
            .pressBounce()
        ) {
          Text(if (contactsGranted) "Revoke in App Settings" else "Grant Contacts Access")
        }
      }
    }

    // Phase 2 Row 3: Optional High-Risk Overlay
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = PermissionSpecs.overlay.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
          )
          StatusBadge(
            granted = overlayGranted,
            grantedText = "Allowed",
            missingText = if (BuildConfig.ALLOW_HIGH_RISK_OVERLAY) "Off" else "Play-Disabled"
          )
        }
        Text(text = PermissionSpecs.overlay.whyNeeded, style = MaterialTheme.typography.bodySmall)
        Text(text = PermissionSpecs.overlay.dataHandled, style = MaterialTheme.typography.bodySmall)
        Text(
          text = PermissionSpecs.overlay.playPolicyNote.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error
        )
        if (BuildConfig.ALLOW_HIGH_RISK_OVERLAY) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Show overlay ONLY on High-risk calls", style = MaterialTheme.typography.bodySmall)
            Switch(
              checked = settings.highRiskOverlayEnabled && overlayGranted,
              onCheckedChange = { enable ->
                if (enable && !overlayGranted) {
                  pendingRationale = PermissionSpecs.overlay
                } else {
                  onToggleHighRiskOverlay(enable)
                }
              }
            )
          }
          OutlinedButton(
            onClick = {
              if (overlayGranted) context.startActivity(PermissionSpecs.overlaySettingsIntent(context))
              else pendingRationale = PermissionSpecs.overlay
            },
            modifier = Modifier
              .fillMaxWidth()
              .pressBounce()
          ) {
            Text(if (overlayGranted) "Revoke Overlay Permission" else "Grant Overlay Permission")
          }
        }
      }
    }

    // Existing Phase 1 Permissions: Microphone, Notifications, Notification Listener, Direct SMS
    PermissionStatusCard(
      spec = PermissionSpecs.microphone,
      isGranted = micGranted,
      actionLabel = if (micGranted) "Revoke in App Settings" else "Grant Microphone",
      onAction = {
        if (micGranted) openAppSystemSettings(context)
        else pendingRationale = PermissionSpecs.microphone
      }
    )

    PermissionStatusCard(
      spec = PermissionSpecs.notifications,
      isGranted = notifGranted,
      actionLabel = if (notifGranted) "Revoke in App Settings" else "Grant Notifications",
      onAction = {
        if (notifGranted) openAppSystemSettings(context)
        else pendingRationale = PermissionSpecs.notifications
      }
    )

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = PermissionSpecs.notificationListener.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold
            )
            Text(
              text = PermissionSpecs.notificationListener.reducedModeNote,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          StatusBadge(granted = notifListenerEnabled, grantedText = "Enabled", missingText = "Off")
        }
        Text(
          text = PermissionSpecs.notificationListener.playPolicyNote.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Scan incoming notifications in memory", style = MaterialTheme.typography.bodySmall)
          Switch(
            checked = settings.notificationScanEnabled && notifListenerEnabled,
            onCheckedChange = { wantEnable ->
              if (wantEnable && !notifListenerEnabled) {
                pendingRationale = PermissionSpecs.notificationListener
              } else {
                onToggleNotificationScan(wantEnable)
              }
            }
          )
        }
        OutlinedButton(
          onClick = { pendingRationale = PermissionSpecs.notificationListener },
          modifier = Modifier
            .fillMaxWidth()
            .pressBounce()
        ) {
          Text(if (notifListenerEnabled) "Revoke / Manage Special Access" else "Enable Special Access")
        }
      }
    }

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = PermissionSpecs.directSms.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold
            )
            Text(
              text = PermissionSpecs.directSms.playPolicyNote.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error
            )
          }
          StatusBadge(
            granted = smsGranted,
            grantedText = "Active",
            missingText = if (BuildConfig.ALLOW_DIRECT_SMS_RECEIVER) "Off" else "Play-Disabled"
          )
        }
        if (BuildConfig.ALLOW_DIRECT_SMS_RECEIVER) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Scan incoming SMS broadcasts", style = MaterialTheme.typography.bodySmall)
            Switch(
              checked = settings.smsReceiverEnabled && smsGranted,
              onCheckedChange = { wantEnable ->
                if (wantEnable && !smsGranted) {
                  pendingRationale = PermissionSpecs.directSms
                } else {
                  onToggleDirectSmsScan(wantEnable)
                }
              }
            )
          }
        } else {
          Text(
            text = "This 'play' build omits RECEIVE_SMS for Google Play policy compliance. Use Share-to-VoiceGuard or Check Clipboard.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
          Text("Data & Cloud Backup Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Upload chunks / URLs / salted hashes to server", style = MaterialTheme.typography.bodyMedium)
            Text("Off = strict on-device processing only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(checked = settings.uploadToServer, onCheckedChange = onToggleUploadToServer)
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Store audio chunks locally", style = MaterialTheme.typography.bodyMedium)
            Text("Off by default; excluded from cloud backups", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(checked = settings.storeRecordings, onCheckedChange = onToggleStoreRecordings)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Default.CheckCircle, contentDescription = null, tint = RiskLowColor, modifier = Modifier.size(18.dp))
          Text(
            text = "Contacts never leave the phone; DB, prefs, and recordings are excluded from backups.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
  }
}

@Composable
private fun PermissionStatusCard(
  spec: PermissionRationaleSpec,
  isGranted: Boolean,
  actionLabel: String,
  statusOverride: String? = null,
  actionEnabled: Boolean = true,
  onAction: () -> Unit
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = spec.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        StatusBadge(
          granted = isGranted,
          grantedText = statusOverride ?: "Granted",
          missingText = statusOverride ?: "Optional / Off"
        )
      }
      Text(text = spec.whyNeeded, style = MaterialTheme.typography.bodySmall)
      Text(
        text = spec.dataHandled,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium
      )
      Text(
        text = spec.reducedModeNote,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Button(
        onClick = onAction,
        enabled = actionEnabled,
        modifier = Modifier
          .fillMaxWidth()
          .pressBounce(enabled = actionEnabled)
      ) {
        Text(actionLabel)
      }
    }
  }
}

@Composable
private fun StatusBadge(granted: Boolean, grantedText: String, missingText: String) {
  Surface(
    color = if (granted) RiskLowContainer else RiskMediumContainer,
    shape = MaterialTheme.shapes.small
  ) {
    Text(
      text = if (granted) grantedText else missingText,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
      color = if (granted) RiskLowColor else RiskMediumColor
    )
  }
}

private fun openAppSystemSettings(context: android.content.Context) {
  val intent = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts("package", context.packageName, null)
  )
  context.startActivity(intent)
}
