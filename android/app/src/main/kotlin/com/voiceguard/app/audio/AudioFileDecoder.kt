package com.voiceguard.app.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DecodedAudioFile(
  val pcmWindows: List<ShortArray>,
  val chunks: List<ByteArray>,
  val mono16kSamples: ShortArray,
  val durationSeconds: Int
)

data class StreamDecodeSummary(
  val channelCount: Int,
  val durationSeconds: Int,
  val windowsEmitted: Int
)

/**
 * Memory-capped streaming audio decoder supporting WAV, MP3, M4A, AAC, OGG, AMR, and 3GP.
 * Streams 16 kHz PCM16 windows (3s window, 1s hop) per channel without loading large files
 * (e.g., 30-minute call recordings) completely into RAM.
 */
class AudioFileDecoder(private val context: Context) {

  companion object {
    const val MAX_STREAM_WINDOWS_PER_CHANNEL = 3600 // ~60 minutes cap
    private const val STREAM_BUFFER_BYTES = 32 * 1024
  }

  suspend fun decodeUriToWavChunks(uri: Uri): Result<DecodedAudioFile> = withContext(Dispatchers.IO) {
    runCatching {
      val collectedWindows = mutableListOf<ShortArray>()
      val summary = streamDecodeUriToChannelWindows(
        uri = uri,
        separateStereoChannels = false
      ) { _, pcmWindow ->
        if (collectedWindows.size < 300) {
          collectedWindows.add(pcmWindow)
        }
      }.getOrThrow()

      if (collectedWindows.isEmpty()) {
        throw IllegalStateException("No decodable audio samples found in file.")
      }
      val chunks = collectedWindows.map { WavEncoder.encodePcm16MonoWav(it, WavEncoder.SAMPLE_RATE_HZ) }
      DecodedAudioFile(
        pcmWindows = collectedWindows,
        chunks = chunks,
        mono16kSamples = collectedWindows.first(),
        durationSeconds = summary.durationSeconds
      )
    }
  }

  /**
   * Streams any supported audio URI into 16 kHz 3-second sliding windows (1s hop) in memory.
   * When [separateStereoChannels] is true and input has 2 channels, emits channel 0 and channel 1
   * independently so caller/callee channels can be evaluated separately.
   */
  suspend fun streamDecodeUriToChannelWindows(
    uri: Uri,
    separateStereoChannels: Boolean = true,
    onWindow: suspend (channelIndex: Int, pcmWindow: ShortArray) -> Unit
  ): Result<StreamDecodeSummary> = withContext(Dispatchers.IO) {
    runCatching {
      val isWav = context.contentResolver.openInputStream(uri)?.use { stream ->
        val probe = ByteArray(12)
        val read = stream.read(probe)
        read == 12 &&
          String(probe, 0, 4, Charsets.US_ASCII) == "RIFF" &&
          String(probe, 8, 4, Charsets.US_ASCII) == "WAVE"
      } ?: throw IllegalArgumentException("Could not open selected audio file.")

      if (isWav) {
        context.contentResolver.openInputStream(uri)?.use { stream ->
          streamDecodeWav(stream, separateStereoChannels, onWindow)
        } ?: throw IllegalArgumentException("Audio stream disappeared before reading.")
      } else {
        streamDecodeWithMediaCodec(uri, separateStereoChannels, onWindow)
      }
    }
  }

  private suspend fun streamDecodeWav(
    rawStream: InputStream,
    separateStereoChannels: Boolean,
    onWindow: suspend (Int, ShortArray) -> Unit
  ): StreamDecodeSummary {
    val input = BufferedInputStream(rawStream, STREAM_BUFFER_BYTES)
    val riffHeader = ByteArray(12)
    if (readFully(input, riffHeader) < 12) {
      throw IllegalArgumentException("Corrupt or truncated WAV header.")
    }

    var channels = 1
    var sampleRate = WavEncoder.SAMPLE_RATE_HZ
    var bitsPerSample = 16
    var audioFormat = 1
    var dataBytesRemaining = -1L

    val chunkHeader = ByteArray(8)
    while (readFully(input, chunkHeader) == 8) {
      val bb = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
      val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
      val size = bb.getInt(4).toLong() and 0xFFFFFFFFL
      when (id) {
        "fmt " -> {
          if (size < 16 || size > 4096) throw IllegalArgumentException("Invalid WAV fmt chunk.")
          val fmtBytes = ByteArray(size.toInt())
          if (readFully(input, fmtBytes) < size.toInt()) {
            throw IllegalArgumentException("Truncated WAV fmt chunk.")
          }
          val fmt = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
          audioFormat = fmt.short.toInt() and 0xFFFF
          channels = fmt.short.toInt() and 0xFFFF
          sampleRate = fmt.int
          fmt.int // byteRate
          fmt.short // blockAlign
          bitsPerSample = fmt.short.toInt() and 0xFFFF
        }
        "data" -> {
          dataBytesRemaining = size
          break
        }
        else -> skipFully(input, size)
      }
    }

    if (audioFormat != 1 || dataBytesRemaining <= 0 || channels <= 0 || sampleRate <= 0) {
      throw IllegalArgumentException("Unsupported WAV encoding or empty data chunk.")
    }
    if (bitsPerSample != 16 && bitsPerSample != 8) {
      throw IllegalArgumentException("Unsupported WAV bit depth: $bitsPerSample")
    }

    val outChannels = if (separateStereoChannels && channels == 2) 2 else 1
    val buffers = Array(outChannels) { SlidingWindowBuffer() }
    val bytesPerFrame = channels * (bitsPerSample / 8)
    val blockBytes = (bytesPerFrame * 2048).coerceAtLeast(bytesPerFrame)
    val ioBuf = ByteArray(blockBytes)

    var totalBytesRead = 0L
    var totalFrames = 0L
    var windowsEmitted = 0

    while (totalBytesRead < dataBytesRemaining) {
      val toRead = min(ioBuf.size.toLong(), dataBytesRemaining - totalBytesRead).toInt()
      val read = input.read(ioBuf, 0, toRead)
      if (read <= 0) break
      val usable = (read / bytesPerFrame) * bytesPerFrame
      if (usable <= 0) break
      totalBytesRead += usable

      val frameCount = usable / bytesPerFrame
      totalFrames += frameCount
      val bb = ByteBuffer.wrap(ioBuf, 0, usable).order(ByteOrder.LITTLE_ENDIAN)

      val chArrays = Array(outChannels) { ShortArray(frameCount) }
      for (f in 0 until frameCount) {
        if (outChannels == 2) {
          chArrays[0][f] = readSampleAsShort(bb, bitsPerSample)
          chArrays[1][f] = readSampleAsShort(bb, bitsPerSample)
        } else {
          var sum = 0L
          for (c in 0 until channels) {
            sum += readSampleAsShort(bb, bitsPerSample)
          }
          chArrays[0][f] = (sum / channels).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
      }

      for (ch in 0 until outChannels) {
        val resampled = WavEncoder.resampleLinear(chArrays[ch], sampleRate, WavEncoder.SAMPLE_RATE_HZ)
        val pending = mutableListOf<ShortArray>()
        buffers[ch].append(resampled) { pending.add(it) }
        for (win in pending) {
          if (windowsEmitted >= MAX_STREAM_WINDOWS_PER_CHANNEL * outChannels) break
          windowsEmitted++
          onWindow(ch, win)
        }
      }
      if (windowsEmitted >= MAX_STREAM_WINDOWS_PER_CHANNEL * outChannels) break
    }

    // Handle clips shorter than 3s gracefully so short recordings still evaluate
    if (windowsEmitted == 0 && totalFrames > 0) {
      for (ch in 0 until outChannels) {
        val partial = buffers[ch].snapshotWindow()
        onWindow(ch, partial)
        windowsEmitted++
      }
    }

    val durationSec = (totalFrames / sampleRate.coerceAtLeast(1)).toInt().coerceAtLeast(1)
    return StreamDecodeSummary(
      channelCount = outChannels,
      durationSeconds = durationSec,
      windowsEmitted = windowsEmitted
    )
  }

  private suspend fun streamDecodeWithMediaCodec(
    uri: Uri,
    separateStereoChannels: Boolean,
    onWindow: suspend (Int, ShortArray) -> Unit
  ): StreamDecodeSummary {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      extractor.setDataSource(context, uri, null)
      var trackIndex = -1
      var trackFormat: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith("audio/")) {
          trackIndex = i
          trackFormat = format
          break
        }
      }
      if (trackIndex < 0 || trackFormat == null) {
        throw IllegalArgumentException("Selected file does not contain an audio track.")
      }

      extractor.selectTrack(trackIndex)
      val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
      var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      var channelCount = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(trackFormat, null, null, 0)
      codec.start()

      var outChannels = if (separateStereoChannels && channelCount == 2) 2 else 1
      var buffers = Array(outChannels) { SlidingWindowBuffer() }

      val bufferInfo = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      val timeoutUs = 10_000L
      var totalFrames = 0L
      var windowsEmitted = 0

      while (!outputDone) {
        if (!inputDone) {
          val inputIndex = codec.dequeueInputBuffer(timeoutUs)
          if (inputIndex >= 0) {
            val inputBuffer = codec.getInputBuffer(inputIndex)!!
            val sampleSize = extractor.readSampleData(inputBuffer, 0)
            if (sampleSize < 0) {
              codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
              extractor.advance()
            }
          }
        }

        val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
        when {
          outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val newFormat = codec.outputFormat
            if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
              sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
              channelCount = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
              val newOutChannels = if (separateStereoChannels && channelCount == 2) 2 else 1
              if (newOutChannels != outChannels) {
                outChannels = newOutChannels
                buffers = Array(outChannels) { SlidingWindowBuffer() }
              }
            }
          }
          outputIndex >= 0 -> {
            val outBuffer = codec.getOutputBuffer(outputIndex)
            if (outBuffer != null && bufferInfo.size > 0) {
              outBuffer.position(bufferInfo.offset)
              outBuffer.limit(bufferInfo.offset + bufferInfo.size)
              val chunkBytes = ByteArray(bufferInfo.size)
              outBuffer.get(chunkBytes)

              val shortCount = chunkBytes.size / 2
              val interleaved = ShortArray(shortCount)
              ByteBuffer.wrap(chunkBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)

              val safeChannels = channelCount.coerceAtLeast(1)
              val frames = shortCount / safeChannels
              totalFrames += frames
              val chArrays = Array(outChannels) { ShortArray(frames) }

              for (f in 0 until frames) {
                val base = f * safeChannels
                if (outChannels == 2 && safeChannels >= 2) {
                  chArrays[0][f] = interleaved[base]
                  chArrays[1][f] = interleaved[base + 1]
                } else {
                  var sum = 0L
                  for (c in 0 until safeChannels) {
                    sum += interleaved[base + c]
                  }
                  chArrays[0][f] = (sum / safeChannels).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
              }

              for (ch in 0 until outChannels) {
                val resampled = WavEncoder.resampleLinear(chArrays[ch], sampleRate, WavEncoder.SAMPLE_RATE_HZ)
                val pending = mutableListOf<ShortArray>()
                buffers[ch].append(resampled) { pending.add(it) }
                for (win in pending) {
                  if (windowsEmitted >= MAX_STREAM_WINDOWS_PER_CHANNEL * outChannels) break
                  windowsEmitted++
                  onWindow(ch, win)
                }
              }
            }
            codec.releaseOutputBuffer(outputIndex, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
              windowsEmitted >= MAX_STREAM_WINDOWS_PER_CHANNEL * outChannels
            ) {
              outputDone = true
            }
          }
        }
      }

      if (windowsEmitted == 0 && totalFrames > 0) {
        for (ch in 0 until outChannels) {
          onWindow(ch, buffers[ch].snapshotWindow())
          windowsEmitted++
        }
      }

      val durationSec = (totalFrames / sampleRate.coerceAtLeast(1)).toInt().coerceAtLeast(1)
      return StreamDecodeSummary(
        channelCount = outChannels,
        durationSeconds = durationSec,
        windowsEmitted = windowsEmitted
      )
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
    }
  }

  private fun readSampleAsShort(bb: ByteBuffer, bitsPerSample: Int): Short =
    if (bitsPerSample == 16) bb.short else (((bb.get().toInt() and 0xFF) - 128) shl 8).toShort()

  private fun readFully(input: InputStream, target: ByteArray): Int {
    var offset = 0
    while (offset < target.size) {
      val read = input.read(target, offset, target.size - offset)
      if (read <= 0) break
      offset += read
    }
    return offset
  }

  private fun skipFully(input: InputStream, bytesToSkip: Long) {
    var remaining = bytesToSkip
    while (remaining > 0) {
      val skipped = input.skip(remaining)
      if (skipped <= 0) {
        if (input.read() < 0) break
        remaining -= 1
      } else {
        remaining -= skipped
      }
    }
  }
}
