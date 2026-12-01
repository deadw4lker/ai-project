package com.voiceguard.app.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class SlidingWindowBufferTest {

  @Test
  fun emitsThreeSecondWindowsEveryOneSecondHop() {
    val buffer = SlidingWindowBuffer(windowSamples = 6, hopSamples = 2)
    val emitted = mutableListOf<List<Short>>()

    // Feed 10 samples (0..9) in small chunks -> should emit at 6, 8, 10
    val input = ShortArray(10) { it.toShort() }
    buffer.append(input.copyOfRange(0, 4)) { emitted.add(it.toList()) }
    assertEquals(0, emitted.size)

    buffer.append(input.copyOfRange(4, 10)) { emitted.add(it.toList()) }
    assertEquals(3, emitted.size)
    assertEquals(listOf<Short>(0, 1, 2, 3, 4, 5), emitted[0])
    assertEquals(listOf<Short>(2, 3, 4, 5, 6, 7), emitted[1])
    assertEquals(listOf<Short>(4, 5, 6, 7, 8, 9), emitted[2])
  }

  @Test
  fun wavEncoderSlidingWindowsMatchLiveThreeSecondOneSecondHop() {
    // 5 seconds at 16 kHz = 80,000 samples -> windows at [0..3s], [1..4s], [2..5s]
    val samples = ShortArray(16_000 * 5) { 42 }
    val windows = WavEncoder.splitIntoSlidingPcmWindows(samples)
    assertEquals(3, windows.size)
    assertEquals(48_000, windows[0].size)
  }
}
