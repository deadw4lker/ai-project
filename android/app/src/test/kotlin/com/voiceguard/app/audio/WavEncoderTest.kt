package com.voiceguard.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WavEncoderTest {

  @Test
  fun encodeAndDecodeRoundTripPreservesMono16kSamples() {
    val samples = ShortArray(1600) { i -> ((i * 37) % 10000).toShort() }
    val wavBytes = WavEncoder.encodePcm16MonoWav(samples, 16000)

    assertEquals(44 + samples.size * 2, wavBytes.size)
    val decoded = WavEncoder.decodeWavToMono16k(wavBytes)
    assertNotNull(decoded)
    assertEquals(samples.size, decoded!!.size)
    assertEquals(samples[123], decoded[123])
  }

  @Test
  fun splitIntoWavChunksProducesFiveSecondSegments() {
    // 11 seconds at 16 kHz = 176,000 samples -> two 5s chunks + one 1s chunk
    val totalSamples = ShortArray(16000 * 11) { 100 }
    val chunks = WavEncoder.splitIntoWavChunks(totalSamples)
    assertEquals(3, chunks.size)
    assertTrue(chunks[0].size == 44 + 80000 * 2)
    assertTrue(chunks[1].size == 44 + 80000 * 2)
    assertTrue(chunks[2].size == 44 + 16000 * 2)
  }
}
