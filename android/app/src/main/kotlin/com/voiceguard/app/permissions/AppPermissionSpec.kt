package com.voiceguard.app.permissions

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.voiceguard.app.BuildConfig
import com.voiceguard.app.sms.VoiceGuardNotificationListenerService

enum class PermissionKind {
  MICROPHONE,
  NOTIFICATIONS,
  CALL_SCREENING_ROLE,
  CONTACTS,
  OVERLAY,
  NOTIFICATION_LISTENER,
  DIRECT_SMS
}

data class PermissionRationaleSpec(
  val kind: PermissionKind,
  val title: String,
  val whyNeeded: String,
  val dataHandled: String,
  val reducedModeNote: String,
  val playPolicyNote: String? = null
)

object PermissionSpecs {

  val microphone = PermissionRationaleSpec(
    kind = PermissionKind.MICROPHONE,
    title = "Microphone (Live Listen)",
    whyNeeded = "Captures speakerphone call audio so VoiceGuard can check for synthetic voice patterns and scam phrases.",
    dataHandled = "Never leaves the phone unless upload is toggled ON; raw audio is processed in memory only.",
    reducedModeNote = "Without this permission, you can still use File Analysis, Call Screening alerts, and the SMS/Link Checker."
  )

  val notifications = PermissionRationaleSpec(
    kind = PermissionKind.NOTIFICATIONS,
    title = "Notifications (Android 13+)",
    whyNeeded = "Displays foreground Live Listen status, incoming unknown-caller heads-up warnings, and phishing alerts.",
    dataHandled = "Local system alerts only; no notification content is uploaded.",
    reducedModeNote = "Without this permission, warnings still appear inside the app."
  )

  val callScreeningRole = PermissionRationaleSpec(
    kind = PermissionKind.CALL_SCREENING_ROLE,
    title = "Call Screening Role (Android 10+)",
    whyNeeded = "Notifies VoiceGuard of incoming calls at ring time without requesting READ_CALL_LOG. Calls are ALWAYS allowed by default.",
    dataHandled = "What never leaves the phone: your call log and contact list. Only a salted SHA-256 number hash is checked if server upload is ON.",
    reducedModeNote = "Without this role, incoming-call pre-answer warnings are skipped; Live Listen & File Analysis still work."
  )

  val contacts = PermissionRationaleSpec(
    kind = PermissionKind.CONTACTS,
    title = "Contacts (Unknown Caller Check)",
    whyNeeded = "Checks locally whether an incoming caller is already saved in your phonebook so friends/family do not trigger false warnings.",
    dataHandled = "What never leaves the phone: contact names, numbers, and phonebook entries. Never uploaded, logged, or backed up.",
    reducedModeNote = "Without READ_CONTACTS, VoiceGuard enters reduced mode and treats incoming numbers as unverified."
  )

  val overlay = PermissionRationaleSpec(
    kind = PermissionKind.OVERLAY,
    title = "High-Risk Call Overlay (Optional, Sideload Only)",
    whyNeeded = "Displays a dismissible warning banner on top of the screen ONLY when an incoming call is rated High risk.",
    dataHandled = "Rendered strictly on-device; falls back silently to heads-up notification if denied.",
    reducedModeNote = "Without overlay permission, VoiceGuard uses standard high-priority heads-up notifications.",
    playPolicyNote = "Play Policy Note: SYSTEM_ALERT_WINDOW is restricted/scrutinized on Google Play around call screens; omitted in the 'play' flavor."
  )

  val notificationListener = PermissionRationaleSpec(
    kind = PermissionKind.NOTIFICATION_LISTENER,
    title = "Notification Listener (Optional Special Access)",
    whyNeeded = "Automatically inspects incoming SMS/messaging notifications for phishing links in real time.",
    dataHandled = "Notification text is scanned locally in memory; only URLs are optionally checked if upload is ON.",
    reducedModeNote = "Without this special access, use Share-to-VoiceGuard or Check Clipboard instead.",
    playPolicyNote = "Play Policy Note: Broad notification access requires prominent disclosure and core anti-phishing justification on Google Play."
  )

  val directSms = PermissionRationaleSpec(
    kind = PermissionKind.DIRECT_SMS,
    title = "Direct SMS Receiver (Non-Play Sideload Flavor Only)",
    whyNeeded = "Receives SMS_RECEIVED broadcasts directly without manual sharing.",
    dataHandled = "SMS text is scanned locally in memory; raw messages are never uploaded without user action.",
    reducedModeNote = "On Google Play builds, RECEIVE_SMS is omitted; use Share-to-VoiceGuard or Check Clipboard.",
    playPolicyNote = "Play Policy Note: RECEIVE_SMS is restricted by Google Play to default SMS handlers and narrow exceptions; disabled in 'play' flavor."
  )

  fun isMicrophoneGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  fun isNotificationsGranted(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }

  fun isContactsGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
      PackageManager.PERMISSION_GRANTED

  fun isCallScreeningSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

  fun isCallScreeningRoleHeld(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
    return roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
      roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
  }

  fun createCallScreeningRoleIntent(context: Context): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
    if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
    return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
  }

  fun isOverlayGranted(context: Context): Boolean =
    BuildConfig.ALLOW_HIGH_RISK_OVERLAY && Settings.canDrawOverlays(context)

  fun overlaySettingsIntent(context: Context): Intent =
    Intent(
      Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
      Uri.parse("package:${context.packageName}")
    )

  fun defaultAppsSettingsIntent(): Intent =
    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)

  fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
      ?: return false
    val cn = ComponentName(context, VoiceGuardNotificationListenerService::class.java)
    return flat.split(":").any { it.equals(cn.flattenToString(), ignoreCase = true) }
  }

  fun isDirectSmsGranted(context: Context): Boolean =
    BuildConfig.ALLOW_DIRECT_SMS_RECEIVER &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
      PackageManager.PERMISSION_GRANTED

  fun notificationListenerSettingsIntent(): Intent =
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}
