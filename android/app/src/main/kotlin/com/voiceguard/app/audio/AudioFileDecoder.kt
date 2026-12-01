package com.voiceguard.app.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DecodedAudioFile(
  val chunks: List<ByteArray>,
  val mono16kSamples: ShortArray,
  val durationSeconds: Int
)

/**
 * Decodes user-selected audio files (WAV, MP3, M4A, OGG, AAC) completely in memory
 * into 16 kHz mono 5-second WAV chunks without storing copies on disk.
 */
class AudioFileDecoder(private val context: Context) {

  suspend fun decodeUriToWavChunks(uri: Uri): Result<DecodedAudioFile> = withContext(Dispatchers.IO) {
    runCatching {
      val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalArgumentException("Could not open selected audio file.")

      val wavPcm = WavEncoder.decodeWavToMono16k(rawBytes)
      val mono16k = wavPcm ?: decodeCompressedAudioWithMediaCodec(uri)
      if (mono16k.isEmpty()) {
        throw IllegalStateException("No decodable audio samples found in file.")
      }

      val chunks = WavEncoder.splitIntoWavChunks(mono16k)
      val duration = (mono16k.size / WavEncoder.SAMPLE_RATE_HZ).coerceAtLeast(1)
      DecodedAudioFile(
        chunks = chunks,
        mono16kSamples = mono16k,
        durationSeconds = duration
      )
    }
  }

  private fun decodeCompressedAudioWithMediaCodec(uri: Uri): ShortArray {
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

      val pcmByteStream = ByteArrayOutputStream()
      val bufferInfo = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      val timeoutUs = 10_000L

      while (!outputDone) {
        if (!inputDone) {
          val inputIndex = codec.dequeueInputBuffer(timeoutUs)
          if (inputIndex >= 0) {
            val inputBuffer = codec.getInputBuffer(inputIndex)!!
            val sampleSize = extractor.readSampleData(inputBuffer, 0)
            if (sampleSize < 0) {
              codec.queueInputBuffer(
                inputIndex,
                0,
                0,
                0L,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM
              )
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
            }
          }
          outputIndex >= 0 -> {
            val outBuffer = codec.getOutputBuffer(outputIndex)
            if (outBuffer != null && bufferInfo.size > 0) {
              outBuffer.position(bufferInfo.offset)
              outBuffer.limit(bufferInfo.offset + bufferInfo.size)
              val chunk = ByteArray(bufferInfo.size)
              outBuffer.get(chunk)
              pcmByteStream.write(chunk)
            }
            codec.releaseOutputBuffer(outputIndex, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              outputDone = true
            }
          }
        }
      }

      val pcmBytes = pcmByteStream.toByteArray()
      val shortCount = pcmBytes.size / 2
      val interleaved = ShortArray(shortCount)
      ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)

      val mono = if (channelCount <= 1) {
        interleaved
      } else {
        val frames = interleaved.size / channelCount
        ShortArray(frames) { idx ->
          var sum = 0L
          val base = idx * channelCount
          for (c in 0 until channelCount) {
            sum += interleaved[base + c]
          }
          (sum / channelCount).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
      }

      return WavEncoder.resampleLinear(mono, sampleRate, WavEncoder.SAMPLE_RATE_HZ)
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
    }
  }
}
