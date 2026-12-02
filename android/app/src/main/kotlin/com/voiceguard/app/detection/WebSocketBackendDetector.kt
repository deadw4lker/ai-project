package com.voiceguard.app.detection

import com.voiceguard.app.security.SecurityUtils
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString

@Serializable
private data class WsAnalyzeResponse(
  @SerialName("ai_probability") val aiProbability: Double = 0.0,
  @SerialName("confidence_label") val confidenceLabel: String = "",
  val disclaimer: String = DeepfakeResult.DEFAULT_DISCLAIMER,
  @SerialName("model_name") val modelName: String = "wav2vec2-aasist",
  val mode: String = "websocket",
  @SerialName("duration_seconds") val durationSeconds: Double = 3.0,
  val error: String? = null
)

/**
 * Streams binary 3s WAV windows over FastAPI WebSocket `/ws/analyze`,
 * falling back transparently to HTTP `POST /analyze` via [httpFallback] if WS fails.
 */
class WebSocketBackendDetector(
  private val serverUrlProvider: () -> String,
  private val requireHttpsProvider: () -> Boolean,
  private val certPinProvider: () -> String,
  private val httpFallback: RemoteBackendDetector
) : VoiceDeepfakeDetector {

  private val json = Json { ignoreUnknownKeys = true }
  private val sendMutex = Mutex()
  private var activeSocket: WebSocket? = null
  private var activeWsUrl: String? = null
  @Volatile
  private var pendingReply: CompletableDeferred<Result<DeepfakeResult>>? = null

  override suspend fun analyzeChunk(wavBytes: ByteArray): Result<DeepfakeResult> {
    val wsResult = sendOverWebSocket(wavBytes)
    if (wsResult.isSuccess) return wsResult
    return httpFallback.analyzeChunk(wavBytes)
  }

  private suspend fun sendOverWebSocket(wavBytes: ByteArray): Result<DeepfakeResult> =
    sendMutex.withLock {
      withContext(Dispatchers.IO) {
        runCatching {
          val baseHttpUrl = RemoteBackendDetector.normalizeBaseUrl(serverUrlProvider())
          if (!SecurityUtils.isValidBackendUrl(baseHttpUrl, requireHttpsProvider())) {
            throw IllegalStateException("Backend URL violates HTTPS policy.")
          }
          val wsUrl = toWebSocketUrl(baseHttpUrl) + "/ws/analyze"
          val socket = ensureConnectedSocket(baseHttpUrl, wsUrl)

          val deferred = CompletableDeferred<Result<DeepfakeResult>>()
          pendingReply = deferred
          val sent = socket.send(wavBytes.toByteString())
          if (!sent) {
            close()
            throw IOException("WebSocket send returned false")
          }
          withTimeout(6000L) {
            deferred.await().getOrThrow()
          }
        }.onFailure {
          pendingReply = null
        }
      }
    }

  private suspend fun ensureConnectedSocket(baseHttpUrl: String, wsUrl: String): WebSocket {
    val current = activeSocket
    if (current != null && activeWsUrl == wsUrl) {
      return current
    }
    close()
    val opened = CompletableDeferred<WebSocket>()
    val client = SecurityUtils.buildOkHttpClient(baseHttpUrl, certPinProvider())
    val request = Request.Builder().url(wsUrl).build()
    val socket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          opened.complete(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
          val reply = pendingReply ?: return
          pendingReply = null
          val parsed = runCatching { json.decodeFromString<WsAnalyzeResponse>(text) }
          parsed.onSuccess { dto ->
            if (!dto.error.isNullOrBlank()) {
              reply.complete(Result.failure(IOException(dto.error)))
            } else {
              val prob = dto.aiProbability.coerceIn(0.0, 0.99)
              val pct = (prob * 100).toInt().coerceIn(1, 99)
              val label = dto.confidenceLabel.ifBlank {
                if (prob >= 0.65) "Likely AI voice ($pct%)" else "Likely human voice ($pct% AI)"
              }
              reply.complete(
                Result.success(
                  DeepfakeResult(
                    aiProbability = prob,
                    confidenceLabel = label,
                    modelName = dto.modelName,
                    mode = dto.mode,
                    durationSeconds = dto.durationSeconds,
                    disclaimer = dto.disclaimer
                  )
                )
              )
            }
          }.onFailure { err ->
            reply.complete(Result.failure(err))
          }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          if (!opened.isCompleted) opened.completeExceptionally(t)
          pendingReply?.complete(Result.failure(t))
          pendingReply = null
          activeSocket = null
          activeWsUrl = null
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          activeSocket = null
          activeWsUrl = null
        }
      }
    )
    val readySocket = withTimeout(4000L) { opened.await() }
    activeSocket = readySocket
    activeWsUrl = wsUrl
    return readySocket
  }

  fun close() {
    runCatching { activeSocket?.close(1000, "Session stopped") }
    activeSocket = null
    activeWsUrl = null
    pendingReply = null
  }

  companion object {
    fun toWebSocketUrl(httpUrl: String): String = when {
      httpUrl.startsWith("https://", ignoreCase = true) ->
        "wss://" + httpUrl.substring("https://".length)
      httpUrl.startsWith("http://", ignoreCase = true) ->
        "ws://" + httpUrl.substring("http://".length)
      else -> "ws://$httpUrl"
    }.trimEnd('/')
  }
}
