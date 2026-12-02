package com.voiceguard.app.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages Android SpeechRecognizer on the main thread for continuous English/Hindi
 * live speech-to-text during speakerphone monitoring.
 */
class SpeechTranscriptionManager(private val context: Context) {

  private val mainHandler = Handler(Looper.getMainLooper())
  private var recognizer: SpeechRecognizer? = null
  private var active = false
  private var languageTag = "en-IN"

  private val _transcript = MutableStateFlow("")
  val transcript: StateFlow<String> = _transcript.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _statusNote = MutableStateFlow<String?>(null)
  val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

  fun start(language: String = "en-IN") {
    languageTag = language
    mainHandler.post {
      if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        _statusNote.value = "On-device SpeechRecognizer unavailable; deepfake audio check still active."
        return@post
      }
      active = true
      _transcript.value = ""
      _partialTranscript.value = ""
      _statusNote.value = null
      createAndStartRecognizer()
    }
  }

  fun stop() {
    active = false
    mainHandler.post {
      runCatching { recognizer?.stopListening() }
      runCatching { recognizer?.destroy() }
      recognizer = null
      _partialTranscript.value = ""
    }
  }

  fun resetTranscript() {
    _transcript.value = ""
    _partialTranscript.value = ""
  }

  private fun createAndStartRecognizer() {
    if (!active) return
    runCatching { recognizer?.destroy() }
    val instance = SpeechRecognizer.createSpeechRecognizer(context)
    recognizer = instance
    instance.setRecognitionListener(object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) {}
      override fun onBeginningOfSpeech() {}
      override fun onRmsChanged(rmsdB: Float) {}
      override fun onBufferReceived(buffer: ByteArray?) {}
      override fun onEndOfSpeech() {}

      override fun onError(error: Int) {
        if (!active) return
        // Restart cleanly after transient no-match or timeout errors
        mainHandler.postDelayed({ startListeningIntent() }, 350L)
      }

      override fun onResults(results: Bundle?) {
        val text = results
          ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          ?.firstOrNull()
          ?.trim()
        if (!text.isNullOrEmpty()) {
          _transcript.value = listOf(_transcript.value, text)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        }
        _partialTranscript.value = ""
        if (active) {
          mainHandler.postDelayed({ startListeningIntent() }, 200L)
        }
      }

      override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults
          ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          ?.firstOrNull()
          ?.trim()
          .orEmpty()
        _partialTranscript.value = partial
      }

      override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    startListeningIntent()
  }

  private fun startListeningIntent() {
    if (!active) return
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
    runCatching { recognizer?.startListening(intent) }
  }
}
