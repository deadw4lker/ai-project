package com.voiceguard.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.voiceGuardDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "voiceguard_prefs"
)

data class UserSettings(
  val serverUrl: String = DEFAULT_SERVER_URL,
  val storeRecordings: Boolean = false,
  val uploadToServer: Boolean = true,
  val consentAccepted: Boolean = false,
  val dpdpConsentTimestampMillis: Long = 0L,
  val speechLanguage: String = "en-IN",
  val notificationScanEnabled: Boolean = false,
  val smsReceiverEnabled: Boolean = false,
  val requireHttpsOnly: Boolean = false,
  val certPinSha256: String = "",
  val warnUnknownCallers: Boolean = false,
  val blockHighRiskCalls: Boolean = false,
  val highRiskOverlayEnabled: Boolean = false,
  val recordingsFolderUri: String = "",
  val autoAnalyzeRecordings: Boolean = false,
  val recordingsConsentAccepted: Boolean = false
) {
  companion object {
    const val DEFAULT_SERVER_URL = "http://10.0.2.2:8000"
  }
}

class UserPreferencesRepository(private val context: Context) {

  private object Keys {
    val SERVER_URL = stringPreferencesKey("server_url")
    val STORE_RECORDINGS = booleanPreferencesKey("store_recordings")
    val UPLOAD_TO_SERVER = booleanPreferencesKey("upload_to_server")
    val CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
    val DPDP_CONSENT_TS = longPreferencesKey("dpdp_consent_ts")
    val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
    val NOTIFICATION_SCAN = booleanPreferencesKey("notification_scan_enabled")
    val SMS_RECEIVER = booleanPreferencesKey("sms_receiver_enabled")
    val REQUIRE_HTTPS = booleanPreferencesKey("require_https_only")
    val CERT_PIN = stringPreferencesKey("cert_pin_sha256")
    val DEVICE_SALT = stringPreferencesKey("device_hash_salt")
    val WARN_UNKNOWN_CALLERS = booleanPreferencesKey("warn_unknown_callers")
    val BLOCK_HIGH_RISK_CALLS = booleanPreferencesKey("block_high_risk_calls")
    val HIGH_RISK_OVERLAY = booleanPreferencesKey("high_risk_overlay_enabled")
    val RECORDINGS_FOLDER_URI = stringPreferencesKey("recordings_folder_uri")
    val AUTO_ANALYZE_RECORDINGS = booleanPreferencesKey("auto_analyze_recordings")
    val RECORDINGS_CONSENT_ACCEPTED = booleanPreferencesKey("recordings_consent_accepted")
  }

  val settings: Flow<UserSettings> = context.voiceGuardDataStore.data.map { prefs ->
    UserSettings(
      serverUrl = prefs[Keys.SERVER_URL] ?: UserSettings.DEFAULT_SERVER_URL,
      storeRecordings = prefs[Keys.STORE_RECORDINGS] ?: false,
      uploadToServer = prefs[Keys.UPLOAD_TO_SERVER] ?: true,
      consentAccepted = prefs[Keys.CONSENT_ACCEPTED] ?: false,
      dpdpConsentTimestampMillis = prefs[Keys.DPDP_CONSENT_TS] ?: 0L,
      speechLanguage = prefs[Keys.SPEECH_LANGUAGE] ?: "en-IN",
      notificationScanEnabled = prefs[Keys.NOTIFICATION_SCAN] ?: false,
      smsReceiverEnabled = prefs[Keys.SMS_RECEIVER] ?: false,
      requireHttpsOnly = prefs[Keys.REQUIRE_HTTPS] ?: false,
      certPinSha256 = prefs[Keys.CERT_PIN] ?: "",
      warnUnknownCallers = prefs[Keys.WARN_UNKNOWN_CALLERS] ?: false,
      blockHighRiskCalls = prefs[Keys.BLOCK_HIGH_RISK_CALLS] ?: false,
      highRiskOverlayEnabled = prefs[Keys.HIGH_RISK_OVERLAY] ?: false,
      recordingsFolderUri = prefs[Keys.RECORDINGS_FOLDER_URI] ?: "",
      autoAnalyzeRecordings = prefs[Keys.AUTO_ANALYZE_RECORDINGS] ?: false,
      recordingsConsentAccepted = prefs[Keys.RECORDINGS_CONSENT_ACCEPTED] ?: false
    )
  }

  suspend fun getOrCreateDeviceSalt(): String {
    val existing = context.voiceGuardDataStore.data.first()[Keys.DEVICE_SALT]
    if (!existing.isNullOrBlank()) return existing
    val generated = UUID.randomUUID().toString()
    context.voiceGuardDataStore.edit { it[Keys.DEVICE_SALT] = generated }
    return generated
  }

  suspend fun setServerUrl(url: String) {
    context.voiceGuardDataStore.edit { it[Keys.SERVER_URL] = url.trim() }
  }

  suspend fun setStoreRecordings(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.STORE_RECORDINGS] = enabled }
  }

  suspend fun setUploadToServer(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.UPLOAD_TO_SERVER] = enabled }
  }

  suspend fun setConsentAccepted(accepted: Boolean) {
    context.voiceGuardDataStore.edit {
      it[Keys.CONSENT_ACCEPTED] = accepted
      if (accepted) {
        it[Keys.DPDP_CONSENT_TS] = System.currentTimeMillis()
      }
    }
  }

  suspend fun setSpeechLanguage(language: String) {
    context.voiceGuardDataStore.edit { it[Keys.SPEECH_LANGUAGE] = language }
  }

  suspend fun setNotificationScanEnabled(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.NOTIFICATION_SCAN] = enabled }
  }

  suspend fun setSmsReceiverEnabled(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.SMS_RECEIVER] = enabled }
  }

  suspend fun setRequireHttpsOnly(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.REQUIRE_HTTPS] = enabled }
  }

  suspend fun setCertPinSha256(pin: String) {
    context.voiceGuardDataStore.edit { it[Keys.CERT_PIN] = pin.trim() }
  }

  suspend fun setWarnUnknownCallers(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.WARN_UNKNOWN_CALLERS] = enabled }
  }

  suspend fun setBlockHighRiskCalls(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.BLOCK_HIGH_RISK_CALLS] = enabled }
  }

  suspend fun setHighRiskOverlayEnabled(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.HIGH_RISK_OVERLAY] = enabled }
  }

  suspend fun setRecordingsFolderUri(uriString: String) {
    context.voiceGuardDataStore.edit { it[Keys.RECORDINGS_FOLDER_URI] = uriString }
  }

  suspend fun setAutoAnalyzeRecordings(enabled: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.AUTO_ANALYZE_RECORDINGS] = enabled }
  }

  suspend fun setRecordingsConsentAccepted(accepted: Boolean) {
    context.voiceGuardDataStore.edit { it[Keys.RECORDINGS_CONSENT_ACCEPTED] = accepted }
  }

  suspend fun resetPreferences() {
    context.voiceGuardDataStore.edit { it.clear() }
  }
}
