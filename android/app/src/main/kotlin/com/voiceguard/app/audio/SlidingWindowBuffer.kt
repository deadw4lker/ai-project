package com.voiceguard.app.audio

/**
 * In-memory PCM16 ring/sliding buffer emitting overlapping windows
 * (default: 3-second window = 48,000 samples, 1-second hop = 16,000 samples at 16 kHz).
 */
class SlidingWindowBuffer(
  val windowSamples: Int = WavEncoder.SAMPLE_RATE_HZ * 3,
  val hopSamples: Int = WavEncoder.SAMPLE_RATE_HZ * 1
) {
  init {
    require(windowSamples > 0) { "windowSamples must be > 0" }
    require(hopSamples in 1..windowSamples) { "hopSamples must be in 1..windowSamples" }
  }

  private val ring = ShortArray(windowSamples)
  private var writeCursor = 0
  private var totalWritten = 0L
  private var samplesSinceEmit = 0

  fun append(samples: ShortArray, onWindowReady: (ShortArray) -> Unit) {
    for (sample in samples) {
      ring[writeCursor] = sample
      writeCursor = (writeCursor + 1) % windowSamples
      totalWritten += 1
      samplesSinceEmit += 1

      if (totalWritten >= windowSamples && samplesSinceEmit >= hopSamples) {
        samplesSinceEmit = 0
        onWindowReady(snapshotWindow())
      }
    }
  }

  fun snapshotWindow(): ShortArray {
    val out = ShortArray(windowSamples)
    val firstLen = windowSamples - writeCursor
    ring.copyInto(out, destinationOffset = 0, startIndex = writeCursor, endIndex = windowSamples)
    if (writeCursor > 0) {
      ring.copyInto(out, destinationOffset = firstLen, startIndex = 0, endIndex = writeCursor)
    }
    return out
  }

  fun reset() {
    ring.fill(0)
    writeCursor = 0
    totalWritten = 0L
    samplesSinceEmit = 0
  }
}
