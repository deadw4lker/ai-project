package com.voiceguard.app.audio

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveSpeechVadTest {

  private val vad = AdaptiveSpeechVad()

  @Test
  fun pureSilenceHasZeroSpeechRatioAndIsSkipped() {
    val silence = ShortArray(WavEncoder.STREAM_WINDOW_SAMPLES) { 0 }
    assertEquals(0.0, vad.speechRatio(silence), 1e-6)
    assertFalse(vad.hasSpeech(silence))
  }

  @Test
  fun voicedToneExceedsSpeechThreshold() {
    val sr = WavEncoder.SAMPLE_RATE_HZ
    val voiced = ShortArray(WavEncoder.STREAM_WINDOW_SAMPLES) { i ->
      (sin(2.0 * PI * 220.0 * i / sr) * 9000.0).toInt().toShort()
    }
    val ratio = vad.speechRatio(voiced, sr)
    assertTrue(ratio > 0.80)
    assertTrue(vad.hasSpeech(voiced, sr))
  }
}
