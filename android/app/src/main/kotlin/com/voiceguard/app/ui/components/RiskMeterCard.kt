package com.voiceguard.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.detection.DeepfakeResult
import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.ui.theme.RiskHighColor
import com.voiceguard.app.ui.theme.RiskHighContainer
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskLowContainer
import com.voiceguard.app.ui.theme.RiskMediumColor
import com.voiceguard.app.ui.theme.RiskMediumContainer

@Composable
fun RiskMeterCard(
  riskLevel: RiskLevel,
  overallPercent: Int,
  voiceLabel: String,
  keywordPercent: Int,
  disclaimer: String = DeepfakeResult.DEFAULT_DISCLAIMER,
  modifier: Modifier = Modifier
) {
  val safePercent = overallPercent.coerceIn(0, 99)
  val animatedProgress by animateFloatAsState(
    targetValue = safePercent / 100f,
    label = "riskProgress"
  )
  val targetColor = when (riskLevel) {
    RiskLevel.LOW -> RiskLowColor
    RiskLevel.MEDIUM -> RiskMediumColor
    RiskLevel.HIGH -> RiskHighColor
  }
  val containerColor = when (riskLevel) {
    RiskLevel.LOW -> RiskLowContainer
    RiskLevel.MEDIUM -> RiskMediumContainer
    RiskLevel.HIGH -> RiskHighContainer
  }
  val accentColor by animateColorAsState(targetValue = targetColor, label = "riskColor")

  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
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
          Icon(
            imageVector = if (riskLevel == RiskLevel.HIGH) Icons.Default.Warning else Icons.Default.Shield,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(28.dp)
          )
          Column {
            Text(
              text = "Overall Scam Risk: ${riskLevel.name}",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = accentColor
            )
            Text(
              text = voiceLabel,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface
            )
          }
        }

        Surface(
          color = containerColor,
          shape = MaterialTheme.shapes.medium
        ) {
          Text(
            text = "$safePercent%",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = accentColor
          )
        }
      }

      LinearProgressIndicator(
        progress = { animatedProgress },
        modifier = Modifier
          .fillMaxWidth()
          .height(10.dp),
        color = accentColor,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        AssistChip(
          onClick = {},
          label = { Text("Voice signal: $voiceLabel") },
          colors = AssistChipDefaults.assistChipColors(containerColor = Color.Transparent)
        )
        AssistChip(
          onClick = {},
          label = { Text("Keyword risk: ${keywordPercent.coerceIn(0, 99)}%") },
          colors = AssistChipDefaults.assistChipColors(containerColor = Color.Transparent)
        )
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
          Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = disclaimer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
      Spacer(modifier = Modifier.height(2.dp))
    }
  }
}
