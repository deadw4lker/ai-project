package com.voiceguard.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.theme.RiskHighColor
import com.voiceguard.app.ui.theme.RiskHighContainer
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskLowContainer
import com.voiceguard.app.ui.theme.RiskMediumColor
import com.voiceguard.app.ui.theme.RiskMediumContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HistoryScreen(
  records: List<AnalysisRecordEntity>,
  onOpenReport: (AnalysisRecordEntity) -> Unit,
  onDeleteRecord: (Long) -> Unit,
  onDeleteAll: () -> Unit,
  modifier: Modifier = Modifier
) {
  var confirmDeleteAll by remember { mutableStateOf(false) }

  if (confirmDeleteAll) {
    AlertDialog(
      onDismissRequest = { confirmDeleteAll = false },
      title = { Text("Delete All History?") },
      text = { Text("This will permanently remove all saved analysis records and any stored audio chunks.") },
      confirmButton = {
        Button(
          onClick = {
            confirmDeleteAll = false
            onDeleteAll()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
          Text("Delete All")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmDeleteAll = false }) {
          Text("Cancel")
        }
      }
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "${records.size} saved analyses",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      if (records.isNotEmpty()) {
        OutlinedButton(
          onClick = { confirmDeleteAll = true },
          modifier = Modifier.pressBounce()
        ) {
          Icon(Icons.Default.DeleteSweep, contentDescription = null)
          Spacer(modifier = Modifier.size(6.dp))
          Text("Delete All")
        }
      }
    }

    if (records.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Icon(
          imageVector = Icons.Default.History,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.size(10.dp))
        Text(
          text = "No analysis history yet",
          style = MaterialTheme.typography.titleMedium
        )
        Text(
          text = "Completed Live Listen sessions and analyzed audio files appear here.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    } else {
      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        items(records, key = { it.id }) { item ->
          HistoryRecordCard(
            record = item,
            onClick = { onOpenReport(item) },
            onDelete = { onDeleteRecord(item.id) }
          )
        }
      }
    }
  }
}

@Composable
private fun HistoryRecordCard(
  record: AnalysisRecordEntity,
  onClick: () -> Unit,
  onDelete: () -> Unit
) {
  val dateStr = remember(record.timestampMillis) {
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(record.timestampMillis))
  }
  val pct = (record.overallScore * 100).roundToInt().coerceIn(0, 99)
  val (fg, bg) = when (record.riskLevel) {
    "HIGH" -> RiskHighColor to RiskHighContainer
    "MEDIUM" -> RiskMediumColor to RiskMediumContainer
    else -> RiskLowColor to RiskLowContainer
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .pressBounce(pressedScale = 0.98f)
      .clickable(onClick = onClick),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top
    ) {
      Box(
        modifier = Modifier
          .width(4.dp)
          .height(40.dp)
          .clip(RoundedCornerShape(2.dp))
          .background(fg)
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Surface(color = bg, shape = MaterialTheme.shapes.small) {
              Text(
                text = "${record.riskLevel} • $pct%",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fg
              )
            }
            Text(
              text = "$pct%",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = fg
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = dateStr,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onDelete) {
              Icon(
                Icons.Default.Delete,
                contentDescription = "Delete record",
                tint = MaterialTheme.colorScheme.secondary
              )
            }
          }
        }

        if (record.callerNumber.isNotBlank()) {
          Text(
            text = "Caller: ${record.callerNumber}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
          )
        }

        Text(
          text = "${record.sourceType.replace('_', ' ')} • ${record.durationSeconds}s • ${record.voiceConfidenceLabel}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (record.transcript.isNotBlank()) {
          Text(
            text = record.transcript,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall
          )
        }

        if (record.matchedKeywordsList.isNotEmpty()) {
          Text(
            text = "Matched: ${record.matchedKeywordsList.joinToString(", ")}",
            style = MaterialTheme.typography.labelSmall,
            color = RiskHighColor
          )
        }
      }
    }
  }
}
