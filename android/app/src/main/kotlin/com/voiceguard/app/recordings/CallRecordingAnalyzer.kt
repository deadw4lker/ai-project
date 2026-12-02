package com.voiceguard.app.recordings

import android.net.Uri
import com.voiceguard.app.audio.AudioFileDecoder
import com.voiceguard.app.audio.VoiceActivityDetector
import com.voiceguard.app.audio.WavEncoder
import com.voiceguard.app.data.local.AnalysisHistoryDao
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.data.local.ProcessedRecordingDao
import com.voiceguard.app.data.local.ProcessedRecordingEntity
import com.voiceguard.app.detection.HybridDetector
import com.voiceguard.app.detection.ScamKeywordDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Streams any call recording URI in memory into 16 kHz sliding windows, runs VAD + HybridDetector
 * per channel (separating stereo channels), aggregates the verdict, and persists only the
 * metadata/verdict in Room (no raw audio stored).
 */
class CallRecordingAnalyzer(
  private val fileDecoder: AudioFileDecoder,
  private val vad: VoiceActivityDetector,
  private val hybridDetector: HybridDetector,
  private val historyDao: AnalysisHistoryDao,
  private val processedDao: ProcessedRecordingDao
) {

  suspend fun analyzeRecording(
    uri: Uri,
    displayName: String,
    sizeBytes: Long,
    lastModifiedMillis: Long,
    sourceType: String = "AUTO_RECORDING",
    optionalTranscript: String = ""
  ): Result<Pair<AnalysisRecordEntity, RecordingAnalysisVerdict>> = withContext(Dispatchers.IO) {
    val channelProbs = mutableMapOf<Int, MutableList<Double>>()
    val channelSpeechSeconds = mutableMapOf<Int, Int>()

    val decodeResult = fileDecoder.streamDecodeUriToChannelWindows(
      uri = uri,
      separateStereoChannels = true
    ) { channelIndex, pcmWindow ->
      if (vad.hasSpeech(pcmWindow, WavEncoder.SAMPLE_RATE_HZ)) {
        channelSpeechSeconds[channelIndex] = (channelSpeechSeconds[channelIndex] ?: 0) + 1
        val wavBytes = WavEncoder.encodePcm16MonoWav(pcmWindow, WavEncoder.SAMPLE_RATE_HZ)
        hybridDetector.analyzeChunk(wavBytes).onSuccess { res ->
          channelProbs.getOrPut(channelIndex) { mutableListOf() }.add(res.aiProbability)
        }
      }
    }

    if (decodeResult.isFailure) {
      val err = decodeResult.exceptionOrNull() ?: IllegalStateException("Corrupt or unreadable audio")
      processedDao.upsert(
        ProcessedRecordingEntity(
          uriString = uri.toString(),
          displayName = displayName,
          sizeBytes = sizeBytes,
          lastModifiedMillis = lastModifiedMillis,
          processedAtMillis = System.currentTimeMillis(),
          status = "CORRUPT"
        )
      )
      return@withContext Result.failure(err)
    }

    val summary = decodeResult.getOrThrow()
    val perChannelVerdicts = (0 until summary.channelCount).map { ch ->
      RecordingVerdictAggregator.aggregateChannel(
        channelIndex = ch,
        speechWindowProbabilities = channelProbs[ch].orEmpty(),
        speechSeconds = channelSpeechSeconds[ch] ?: 0
      )
    }

    val verdict = RecordingVerdictAggregator.selectHigherRiskChannel(
      channelResults = perChannelVerdicts,
      transcript = optionalTranscript,
      modelPassedShipGates = false
    )

    val keywordResult = ScamKeywordDetector.analyze(optionalTranscript)
    val record = AnalysisRecordEntity(
      timestampMillis = System.currentTimeMillis(),
      durationSeconds = summary.durationSeconds,
      sourceType = sourceType,
      aiProbability = verdict.score,
      keywordScore = keywordResult.score,
      overallScore = verdict.score,
      riskLevel = verdict.riskLevel.name,
      voiceConfidenceLabel = verdict.label,
      transcript = optionalTranscript,
      matchedKeywordsCsv = verdict.matchedKeywords.joinToString("|"),
      savedAudioPath = null, // Never store raw audio
      senderId = displayName,
      reasonsCsv = verdict.reasons.joinToString("|"),
      isExperimental = verdict.isExperimental
    )

    val rowId = historyDao.insert(record)
    processedDao.upsert(
      ProcessedRecordingEntity(
        uriString = uri.toString(),
        displayName = displayName,
        sizeBytes = sizeBytes,
        lastModifiedMillis = lastModifiedMillis,
        processedAtMillis = System.currentTimeMillis(),
        status = "ANALYZED"
      )
    )
    Result.success(record.copy(id = rowId) to verdict)
  }
}
