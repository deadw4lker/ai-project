package com.voiceguard.app.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.detection.DeepfakeResult
import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.ui.components.RiskMeterCard
import com.voiceguard.app.ui.components.pressBounce

data class LiveResultUiState(
  val isListening: Boolean = false,
  val isAnalyzingFile: Boolean = false,
  val sourceLabel: String = "Live Speakerphone Monitor",
  val statusMessage: String = "Tap Start Listening and place your call on speakerphone.",
  val chunksProcessed: Int = 0,
  val durationSeconds: Int = 0,
  val riskLevel: RiskLevel = RiskLevel.LOW,
  val overallPercent: Int = 0,
  val voiceConfidenceLabel: String = "Ready — awaiting audio",
  val inferenceModeLabel: String = "on-device only",
  val isSpeechDetected: Boolean = true,
  val sustainedAlertActive: Boolean = false,
  val keywordPercent: Int = 0,
  val transcript: String = "",
  val matchedKeywords: List<String> = emptyList(),
  val disclaimer: String = DeepfakeResult.DEFAULT_DISCLAIMER,
  val errorBanner: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveResultScreen(
  state: LiveResultUiState,
  onStartListening: () -> Unit,
  onStopListening: () -> Unit,
  onSimulateDummyChunk: () -> Unit,
  onTranscriptEdited: (String) -> Unit,
  onOpenReport: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(
          text = state.sourceLabel,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = state.statusMessage,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Text(
        text = "${state.durationSeconds}s · ${state.chunksProcessed} windows",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.tertiary
      )
    }

    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.small
      ) {
        Text(
          text = "Mode: ${state.inferenceModeLabel}",
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          style = MaterialTheme.typography.labelSmall
        )
      }
      if (state.isListening && !state.isSpeechDetected) {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = MaterialTheme.shapes.small
        ) {
          Text(
            text = "Listening... no speech detected",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall
          )
        }
      }
      if (state.sustainedAlertActive) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.small
        ) {
          Text(
            text = "Sustained High Risk (3s+)",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }

    if (state.isAnalyzingFile) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    RiskMeterCard(
      riskLevel = state.riskLevel,
      overallPercent = state.overallPercent,
      voiceLabel = state.voiceConfidenceLabel,
      keywordPercent = state.keywordPercent,
      disclaimer = state.disclaimer
    )

    if (state.errorBanner != null) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
      ) {
        Text(
          text = state.errorBanner,
          modifier = Modifier.padding(12.dp),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (state.isListening) {
        Button(
          onClick = onStopListening,
          modifier = Modifier
            .weight(1f)
            .pressBounce(),
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
          Icon(Icons.Default.Stop, contentDescription = null)
          Spacer(modifier = Modifier.size(8.dp))
          Text("Stop & Save")
        }
      } else {
        Button(
          onClick = onStartListening,
          enabled = !state.isAnalyzingFile,
          modifier = Modifier
            .weight(1f)
            .pressBounce(enabled = !state.isAnalyzingFile)
        ) {
          Icon(Icons.Default.Mic, contentDescription = null)
          Spacer(modifier = Modifier.size(8.dp))
          Text("Start Listening")
        }
      }

      OutlinedButton(
        onClick = onSimulateDummyChunk,
        enabled = !state.isListening && !state.isAnalyzingFile,
        modifier = Modifier.pressBounce(
          enabled = !state.isListening && !state.isAnalyzingFile
        ),
        colors = ButtonDefaults.outlinedButtonColors(
          contentColor = MaterialTheme.colorScheme.tertiary
        )
      ) {
        Text("Try a sample")
      }
    }

    if (state.riskLevel == RiskLevel.HIGH || state.overallPercent >= 65) {
      Button(
        onClick = onOpenReport,
        modifier = Modifier
          .fillMaxWidth()
          .pressBounce(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
      ) {
        Icon(Icons.Default.Report, contentDescription = null)
        Spacer(modifier = Modifier.size(8.dp))
        Text("High Risk — Open Report Helper")
      }
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "Matched Scam Phrases (${state.matchedKeywords.size})",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold
        )
        if (state.matchedKeywords.isEmpty()) {
          Text(
            text = "No English or Hindi scam keywords detected yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            state.matchedKeywords.forEach { keyword ->
              AssistChip(onClick = {}, label = { Text(keyword) })
            }
          }
        }
      }
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "Transcript (SpeechRecognizer / File Notes)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold
        )
        if (state.isListening) {
          Text(
            text = state.transcript.ifBlank {
              "Listening for speech (English / Hindi)... Speak or play call audio on speaker."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.transcript.isBlank()) {
              MaterialTheme.colorScheme.onSurfaceVariant
            } else {
              MaterialTheme.colorScheme.onSurface
            }
          )
        } else {
          OutlinedTextField(
            value = state.transcript,
            onValueChange = onTranscriptEdited,
            label = { Text("Transcript or spoken phrases (auto-scored)") },
            placeholder = { Text("e.g. CBI digital arrest, share OTP, KYC update...") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
          )
        }
      }
    }
  }
}
