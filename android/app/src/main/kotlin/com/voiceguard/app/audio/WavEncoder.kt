package com.voiceguard.app.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

object WavEncoder {
  const val SAMPLE_RATE_HZ = 16_000
  const val CHUNK_DURATION_SECONDS = 5
  const val CHUNK_SAMPLE_COUNT = SAMPLE_RATE_HZ * CHUNK_DURATION_SECONDS

  /**
   * Encodes 16-bit PCM mono samples into a standard RIFF/WAVE byte array in memory.
   */
  fun encodePcm16MonoWav(
    samples: ShortArray,
    sampleRate: Int = SAMPLE_RATE_HZ
  ): ByteArray {
    val dataSize = samples.size * 2
    val byteRate = sampleRate * 2
    val totalSize = 44 + dataSize
    val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

    // RIFF header
    buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
    buffer.putInt(36 + dataSize)
    buffer.put("WAVE".toByteArray(Charsets.US_ASCII))

    // fmt subchunk
    buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
    buffer.putInt(16) // PCM chunk size
    buffer.putShort(1) // PCM format
    buffer.putShort(1) // Mono
    buffer.putInt(sampleRate)
    buffer.putInt(byteRate)
    buffer.putShort(2) // Block align
    buffer.putShort(16) // Bits per sample

    // data subchunk
    buffer.put("data".toByteArray(Charsets.US_ASCII))
    buffer.putInt(dataSize)
    for (sample in samples) {
      buffer.putShort(sample)
    }
    return buffer.array()
  }

  /**
   * Decodes a PCM WAV file in memory into mono 16 kHz [ShortArray] samples.
   * Returns null if the payload is not a valid uncompressed PCM WAV.
   */
  fun decodeWavToMono16k(wavBytes: ByteArray): ShortArray? {
    if (wavBytes.size < 44) return null
    val header = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
    val riff = ByteArray(4).also { header.get(it) }
    if (String(riff, Charsets.US_ASCII) != "RIFF") return null
    header.int // file size
    val wave = ByteArray(4).also { header.get(it) }
    if (String(wave, Charsets.US_ASCII) != "WAVE") return null

    var channels = 1
    var sampleRate = SAMPLE_RATE_HZ
    var bitsPerSample = 16
    var audioFormat = 1
    var dataOffset = -1
    var dataSize = 0

    while (header.remaining() >= 8) {
      val chunkIdBytes = ByteArray(4).also { header.get(it) }
      val chunkId = String(chunkIdBytes, Charsets.US_ASCII)
      val chunkSize = header.int
      if (chunkSize < 0 || chunkSize > header.remaining()) break

      when (chunkId) {
        "fmt " -> {
          if (chunkSize < 16) return null
          audioFormat = header.short.toInt() and 0xFFFF
          channels = header.short.toInt() and 0xFFFF
          sampleRate = header.int
          header.int // byteRate
          header.short // blockAlign
          bitsPerSample = header.short.toInt() and 0xFFFF
          val extra = chunkSize - 16
          if (extra > 0) header.position(header.position() + extra)
        }
        "data" -> {
          dataOffset = header.position()
          dataSize = chunkSize
          break
        }
        else -> {
          header.position(header.position() + chunkSize)
        }
      }
    }

    if (audioFormat != 1 || dataOffset < 0 || channels <= 0 || sampleRate <= 0) return null
    if (bitsPerSample != 16 && bitsPerSample != 8) return null

    val bytesPerFrame = channels * (bitsPerSample / 8)
    val frameCount = dataSize / bytesPerFrame
    if (frameCount <= 0) return ShortArray(0)

    val dataBuf = ByteBuffer.wrap(wavBytes, dataOffset, frameCount * bytesPerFrame)
      .order(ByteOrder.LITTLE_ENDIAN)
    val mono = ShortArray(frameCount)
    for (i in 0 until frameCount) {
      var sum = 0L
      for (c in 0 until channels) {
        val sample = if (bitsPerSample == 16) {
          dataBuf.short.toInt()
        } else {
          ((dataBuf.get().toInt() and 0xFF) - 128) shl 8
        }
        sum += sample
      }
      mono[i] = (sum / channels).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    return resampleLinear(mono, sampleRate, SAMPLE_RATE_HZ)
  }

  /**
   * Splits a 16 kHz mono sample array into 5-second WAV byte chunks.
   */
  fun splitIntoWavChunks(
    mono16kSamples: ShortArray,
    chunkSampleCount: Int = CHUNK_SAMPLE_COUNT
  ): List<ByteArray> {
    if (mono16kSamples.isEmpty()) return emptyList()
    val chunks = mutableListOf<ByteArray>()
    var offset = 0
    while (offset < mono16kSamples.size) {
      val end = min(offset + chunkSampleCount, mono16kSamples.size)
      val slice = mono16kSamples.copyOfRange(offset, end)
      // Skip tiny trailing fragments < 0.4s unless it is the only chunk
      if (slice.size >= SAMPLE_RATE_HZ / 2 || chunks.isEmpty()) {
        chunks.add(encodePcm16MonoWav(slice, SAMPLE_RATE_HZ))
      }
      offset = end
    }
    return chunks
  }

  fun resampleLinear(
    input: ShortArray,
    fromRate: Int,
    toRate: Int
  ): ShortArray {
    if (input.isEmpty() || fromRate == toRate) return input
    val outputLength = ((input.size.toLong() * toRate) / fromRate).toInt().coerceAtLeast(1)
    val output = ShortArray(outputLength)
    val ratio = fromRate.toDouble() / toRate.toDouble()
    for (i in 0 until outputLength) {
      val srcPos = i * ratio
      val idx = srcPos.toInt().coerceIn(0, input.lastIndex)
      val nextIdx = (idx + 1).coerceIn(0, input.lastIndex)
      val frac = srcPos - idx
      val interp = input[idx] * (1.0 - frac) + input[nextIdx] * frac
      output[i] = interp.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
    return output
  }

  fun combineShortBuffers(chunks: List<ShortArray>): ShortArray {
    val out = ByteArrayOutputStream()
    val total = chunks.sumOf { it.size }
    val result = ShortArray(total)
    var pos = 0
    for (c in chunks) {
      c.copyInto(result, pos)
      pos += c.size
    }
    out.close()
    return result
  }
}
