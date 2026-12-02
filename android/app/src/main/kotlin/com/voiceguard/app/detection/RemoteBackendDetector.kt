package com.voiceguard.app.detection

import com.voiceguard.app.security.SecurityUtils
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class AnalyzeApiResponse(
  @SerialName("ai_probability") val aiProbability: Double,
  @SerialName("risk_level") val riskLevel: String = "LOW",
  @SerialName("confidence_label") val confidenceLabel: String = "",
  val disclaimer: String = DeepfakeResult.DEFAULT_DISCLAIMER,
  @SerialName("model_name") val modelName: String = "wav2vec2-aasist",
  val mode: String = "remote",
  @SerialName("duration_seconds") val durationSeconds: Double = 5.0
)

/**
 * Calls the Python FastAPI backend `POST /analyze` endpoint with 16 kHz mono WAV bytes.
 */
class RemoteBackendDetector(
  private val serverUrlProvider: () -> String,
  private val requireHttpsProvider: () -> Boolean = { false },
  private val certPinProvider: () -> String = { "" }
) : VoiceDeepfakeDetector {

  private val json = Json { ignoreUnknownKeys = true }

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        val baseUrl = normalizeBaseUrl(serverUrlProvider())
        if (!SecurityUtils.isValidBackendUrl(baseUrl, requireHttpsProvider())) {
          throw IllegalStateException("Backend URL must use HTTPS when HTTPS-only mode is enabled.")
        }
        val client = SecurityUtils.buildOkHttpClient(baseUrl, certPinProvider())

        val requestBody = MultipartBody.Builder()
          .setType(MultipartBody.FORM)
          .addFormDataPart(
            name = "file",
            filename = "chunk.wav",
            body = wavBytes.toRequestBody("audio/wav".toMediaType())
          )
          .build()

        val request = Request.Builder()
          .url("$baseUrl/analyze")
          .post(requestBody)
          .build()

        client.newCall(request).execute().use { response ->
          val bodyString = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Backend returned HTTP ${response.code}: $bodyString")
          }
          val parsed = json.decodeFromString<AnalyzeApiResponse>(bodyString)
          val boundedProb = parsed.aiProbability.coerceIn(0.0, 0.99)
          val pct = (boundedProb * 100).toInt().coerceIn(1, 99)
          val label = parsed.confidenceLabel.ifBlank {
            if (boundedProb >= 0.65) "Likely AI voice ($pct%)" else "Likely human voice ($pct% AI)"
          }
          DeepfakeResult(
            aiProbability = boundedProb,
            confidenceLabel = label,
            modelName = parsed.modelName,
            mode = parsed.mode,
            durationSeconds = parsed.durationSeconds,
            disclaimer = parsed.disclaimer
          )
        }
      }
    }

  suspend fun checkHealth(urlOverride: String? = null): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val baseUrl = normalizeBaseUrl(urlOverride ?: serverUrlProvider())
      if (!SecurityUtils.isValidBackendUrl(baseUrl, requireHttpsProvider())) {
        throw IllegalStateException("Backend URL must use HTTPS when HTTPS-only mode is enabled.")
      }
      val client = SecurityUtils.buildOkHttpClient(baseUrl, certPinProvider())
      val request = Request.Builder().url("$baseUrl/health").get().build()
      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw IOException("HTTP ${response.code}: $body")
        }
        body
      }
    }
  }

  companion object {
    fun normalizeBaseUrl(raw: String): String =
      raw.trim().trimEnd('/').ifEmpty { "http://10.0.2.2:8000" }
  }
}
