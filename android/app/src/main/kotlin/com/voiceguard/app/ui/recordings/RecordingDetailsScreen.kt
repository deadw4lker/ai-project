package com.voiceguard.app.ui.recordings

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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.theme.RiskHighColor
import com.voiceguard.app.ui.theme.RiskHighContainer
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskLowContainer
import com.voiceguard.app.ui.theme.RiskMediumColor
import com.voiceguard.app.ui.theme.RiskMediumContainer
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordingDetailsScreen(
  record: AnalysisRecordEntity?,
  onOpenReportHelper: (AnalysisRecordEntity) -> Unit,
  modifier: Modifier = Modifier
) {
  if (record == null) {
    Column(
      modifier = modifier.fillMaxSize().padding(24.dp),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(48.dp))
      Spacer(modifier = Modifier.size(12.dp))
      Text("No recording analysis selected yet.", style = MaterialTheme.typography.titleMedium)
    }
    return
  }

  val pct = (record.overallScore * 100).roundToInt().coerceIn(0, 99)
  val (fg, bg) = when (record.riskLevel) {
    "HIGH" -> RiskHighColor to RiskHighContainer
    "MEDIUM" -> RiskMediumColor to RiskMediumContainer
    else -> RiskLowColor to RiskLowContainer
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(color = bg, shape = MaterialTheme.shapes.medium) {
            Text(
              text = record.voiceConfidenceLabel,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = fg
            )
          }
          if (record.isExperimental) {
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = MaterialTheme.shapes.small
            ) {
              Text(
                text = "Experimental",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
              )
            }
          }
        }

        Text(
          text = "File: ${record.senderId.ifBlank { "Call Recording" }} • ${record.durationSeconds}s • Score: $pct%",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium
        )

        if (record.reasonsList.isNotEmpty()) {
          Text("Why this verdict:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
          record.reasonsList.forEach { reason ->
            Text("• $reason", style = MaterialTheme.typography.bodySmall)
          }
        }

        if (record.matchedKeywordsList.isNotEmpty()) {
          Text("Matched Scam Keywords:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            record.matchedKeywordsList.forEach { kw ->
              AssistChip(onClick = {}, label = { Text(kw) })
            }
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          shape = MaterialTheme.shapes.small
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
          ) {
            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
              text = "Assessment, not proof. No raw audio was stored by VoiceGuard.",
              style = MaterialTheme.typography.bodySmall
            )
          }
        }
      }
    }

    Button(
      onClick = { onOpenReportHelper(record) },
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce(),
      colors = ButtonDefaults.buttonColors(
        containerColor = if (record.riskLevel == "HIGH") {
          MaterialTheme.colorScheme.error
        } else {
          MaterialTheme.colorScheme.primary
        }
      )
    ) {
      Icon(Icons.Default.Report, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Open Report Helper (User-Confirmed)")
    }
  }
}
