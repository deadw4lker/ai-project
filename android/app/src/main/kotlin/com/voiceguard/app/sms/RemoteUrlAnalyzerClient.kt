package com.voiceguard.app.sms

import com.voiceguard.app.security.SecurityUtils
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class AnalyzeUrlRequest(
  val url: String,
  val text: String = "",
  @SerialName("sender_hash") val senderHash: String? = null
)

@Serializable
data class RemoteUrlInspectResponse(
  @SerialName("original_url") val originalUrl: String,
  @SerialName("expanded_url") val expandedUrl: String,
  @SerialName("redirect_count") val redirectCount: Int = 0,
  @SerialName("safe_browsing_threat") val safeBrowsingThreat: String? = null,
  @SerialName("ssl_valid") val sslValid: Boolean? = null,
  @SerialName("domain_age_days") val domainAgeDays: Int? = null,
  @SerialName("risk_score") val riskScore: Double = 0.0,
  val reasons: List<String> = emptyList(),
  @SerialName("advisory_explanation") val advisoryExplanation: String? = null
)

/**
 * Optional L2/L5 backend URL expansion & Safe Browsing client.
 * Only called when the user has enabled server upload in Settings.
 */
class RemoteUrlAnalyzerClient(
  private val serverUrlProvider: () -> String,
  private val requireHttpsProvider: () -> Boolean,
  private val certPinProvider: () -> String
) {
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun inspectUrl(
    url: String,
    messageText: String = "",
    senderHash: String? = null
  ): Result<RemoteUrlInspectResponse> = withContext(Dispatchers.IO) {
    runCatching {
      val baseUrl = serverUrlProvider().trim().trimEnd('/')
      if (!SecurityUtils.isValidBackendUrl(baseUrl, requireHttpsProvider())) {
        throw IllegalStateException("Backend URL does not meet current HTTPS policy.")
      }
      val client = SecurityUtils.buildOkHttpClient(baseUrl, certPinProvider())
      val payload = json.encodeToString(
        AnalyzeUrlRequest(url = url, text = messageText.take(2000), senderHash = senderHash)
      )
      val request = Request.Builder()
        .url("$baseUrl/analyze-url")
        .post(payload.toRequestBody("application/json".toMediaType()))
        .build()

      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw IOException("Backend /analyze-url HTTP ${response.code}: $body")
        }
        json.decodeFromString<RemoteUrlInspectResponse>(body)
      }
    }
  }
}
