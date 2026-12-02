package com.voiceguard.app.calls

import com.voiceguard.app.security.SecurityUtils
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class CheckCallerHashRequest(
  @SerialName("number_hash") val numberHash: String
)

@Serializable
data class CallerReputationResponse(
  val reported: Boolean = false,
  @SerialName("reputation_score") val reputationScore: Double = 0.0,
  @SerialName("report_count") val reportCount: Int = 0
)

/**
 * Checks only a salted SHA-256 hash of a normalized phone number against the backend
 * community-reported fraud list, with a tight 1100 ms timeout for CallScreeningService.
 * Raw phone numbers and contacts never leave the device.
 */
class RemoteCallerReputationClient(
  private val serverUrlProvider: () -> String,
  private val requireHttpsProvider: () -> Boolean
) {
  private val json = Json { ignoreUnknownKeys = true }
  private val fastClient = OkHttpClient.Builder()
    .connectTimeout(900, TimeUnit.MILLISECONDS)
    .readTimeout(1100, TimeUnit.MILLISECONDS)
    .writeTimeout(900, TimeUnit.MILLISECONDS)
    .build()

  suspend fun checkHashedNumber(
    normalizedE164OrRaw: String,
    salt: String
  ): Result<CallerReputationResponse> = withContext(Dispatchers.IO) {
    runCatching {
      val baseUrl = serverUrlProvider().trim().trimEnd('/')
      if (!SecurityUtils.isValidBackendUrl(baseUrl, requireHttpsProvider())) {
        throw IllegalStateException("Backend URL violates HTTPS policy.")
      }
      val numberHash = SecurityUtils.hashIdentifier(normalizedE164OrRaw, salt)
      val body = json.encodeToString(CheckCallerHashRequest(numberHash = numberHash))
      val request = Request.Builder()
        .url("$baseUrl/check-caller-hash")
        .post(body.toRequestBody("application/json".toMediaType()))
        .build()

      fastClient.newCall(request).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IOException("HTTP ${resp.code}: $raw")
        }
        json.decodeFromString<CallerReputationResponse>(raw)
      }
    }
  }
}
