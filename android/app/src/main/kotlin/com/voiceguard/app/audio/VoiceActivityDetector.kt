package com.voiceguard.app.audio

import kotlin.math.sqrt

/**
 * Abstraction for Voice Activity Detection (WebRTC-style adaptive VAD now,
 * or Silero ONNX/TFLite VAD in Phase 4).
 */
interface VoiceActivityDetector {
  fun speechRatio(pcm16Samples: ShortArray, sampleRate: Int = WavEncoder.SAMPLE_RATE_HZ): Double
  fun hasSpeech(
    pcm16Samples: ShortArray,
    sampleRate: Int = WavEncoder.SAMPLE_RATE_HZ,
    minSpeechRatio: Double = DEFAULT_MIN_SPEECH_RATIO
  ): Boolean = speechRatio(pcm16Samples, sampleRate) >= minSpeechRatio

  companion object {
    const val DEFAULT_MIN_SPEECH_RATIO = 0.20
  }
}

/**
 * Lightweight 20ms-frame adaptive energy + zero-crossing-rate VAD (WebRTC-style).
 * Skips pure silence and non-speech static without requiring native JNI libraries.
 */
class AdaptiveSpeechVad(
  private val frameDurationMs: Int = 20,
  private val minRmsNormalized: Double = 0.012
) : VoiceActivityDetector {

  override fun speechRatio(pcm16Samples: ShortArray, sampleRate: Int): Double {
    if (pcm16Samples.isEmpty() || sampleRate <= 0) return 0.0
    val frameSamples = ((sampleRate * frameDurationMs) / 1000).coerceAtLeast(160)
    val frameCount = pcm16Samples.size / frameSamples
    if (frameCount <= 0) return 0.0

    var speechFrames = 0
    for (f in 0 until frameCount) {
      val start = f * frameSamples
      val end = start + frameSamples
      var sumSq = 0.0
      var zeroCrossings = 0
      var prev = pcm16Samples[start].toInt()
      for (i in start until end) {
        val sample = pcm16Samples[i].toInt()
        val norm = sample / 32768.0
        sumSq += norm * norm
        if (i > start && ((sample >= 0 && prev < 0) || (sample < 0 && prev >= 0))) {
          zeroCrossings += 1
        }
        prev = sample
      }
      val rms = sqrt(sumSq / frameSamples)
      val zcr = zeroCrossings.toDouble() / (frameSamples - 1)
      // Speech frames have sufficient energy and voiced/fricative ZCR (0.01..0.48)
      if (rms >= minRmsNormalized && zcr in 0.01..0.48) {
        speechFrames += 1
      }
    }
    return speechFrames.toDouble() / frameCount.toDouble()
  }
}

/**
 * Adapter stub for Silero VAD (ONNX/TFLite) to be enabled in Phase 4 alongside model assets.
 */
class SileroVadStub(
  private val fallback: VoiceActivityDetector = AdaptiveSpeechVad()
) : VoiceActivityDetector {
  override fun speechRatio(pcm16Samples: ShortArray, sampleRate: Int): Double =
    fallback.speechRatio(pcm16Samples, sampleRate)
}
