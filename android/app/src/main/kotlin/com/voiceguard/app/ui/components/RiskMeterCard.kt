package com.voiceguard.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voiceguard.app.detection.DeepfakeResult
import com.voiceguard.app.detection.RiskLevel
import com.voiceguard.app.ui.theme.RiskHighColor
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskMediumColor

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
  val accentColor by animateColorAsState(targetValue = targetColor, label = "riskColor")

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          Eyebrow("Scam risk")
          Row(verticalAlignment = Alignment.Bottom) {
            Text(
              text = "$safePercent",
              style = MaterialTheme.typography.displayMedium,
              fontWeight = FontWeight.Bold,
              color = accentColor
            )
            Text(
              text = "%",
              style = MaterialTheme.typography.titleLarge,
              color = accentColor,
              modifier = Modifier.padding(start = 2.dp, bottom = 7.dp)
            )
          }
          Text(
            text = voiceLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
          )
        }

        Surface(
          color = accentColor.copy(alpha = 0.15f),
          shape = MaterialTheme.shapes.medium
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Icon(
              imageVector = if (riskLevel == RiskLevel.HIGH) Icons.Default.Warning else Icons.Default.Shield,
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(20.dp)
            )
            Text(
              text = riskLevel.name,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = accentColor
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          for (index in 0 until 10) {
            val zoneColor = when {
              index < 4 -> RiskLowColor
              index < 7 -> RiskMediumColor
              else -> RiskHighColor
            }
            val active = index * 10 < (animatedProgress * 100f).toInt().coerceAtLeast(safePercent)
            Box(
              modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (active) zoneColor else zoneColor.copy(alpha = 0.16f))
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = "LOW",
            style = MaterialTheme.typography.labelSmall,
            color = RiskLowColor
          )
          Text(
            text = "CAUTION",
            style = MaterialTheme.typography.labelSmall,
            color = RiskMediumColor
          )
          Text(
            text = "HIGH",
            style = MaterialTheme.typography.labelSmall,
            color = RiskHighColor
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        MetricPill(
          label = "Voice signal",
          value = voiceLabel,
          modifier = Modifier.weight(1f)
        )
        MetricPill(
          label = "Keyword risk",
          value = "${keywordPercent.coerceIn(0, 99)}%",
          modifier = Modifier.weight(1f)
        )
      }

      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.Top
        ) {
          Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.secondary
          )
          Text(
            text = disclaimer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
      Spacer(modifier = Modifier.height(0.dp))
    }
  }
}

@Composable
private fun MetricPill(
  label: String,
  value: String,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier,
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    shape = MaterialTheme.shapes.small
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Text(
        text = value,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
