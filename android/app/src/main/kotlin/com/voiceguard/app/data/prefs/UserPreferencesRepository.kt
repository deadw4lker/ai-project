package com.voiceguard.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.voiceGuardDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "voiceguard_prefs"
)

data class UserSettings(
  val serverUrl: String = DEFAULT_SERVER_URL,
  val storeRecordings: Boolean = false,
  val uploadToServer: Boolean = true,
  val consentAccepted: Boolean = false,
  val speechLanguage: String = "en-IN"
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
    val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
  }

  val settings: Flow<UserSettings> = context.voiceGuardDataStore.data.map { prefs ->
    UserSettings(
      serverUrl = prefs[Keys.SERVER_URL] ?: UserSettings.DEFAULT_SERVER_URL,
      storeRecordings = prefs[Keys.STORE_RECORDINGS] ?: false,
      uploadToServer = prefs[Keys.UPLOAD_TO_SERVER] ?: true,
      consentAccepted = prefs[Keys.CONSENT_ACCEPTED] ?: false,
      speechLanguage = prefs[Keys.SPEECH_LANGUAGE] ?: "en-IN"
    )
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
    context.voiceGuardDataStore.edit { it[Keys.CONSENT_ACCEPTED] = accepted }
  }

  suspend fun setSpeechLanguage(language: String) {
    context.voiceGuardDataStore.edit { it[Keys.SPEECH_LANGUAGE] = language }
  }

  suspend fun resetPreferences() {
    context.voiceGuardDataStore.edit { it.clear() }
  }
}
