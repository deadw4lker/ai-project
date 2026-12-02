package com.voiceguard.app.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.voiceguard.app.ui.components.SignalMotif
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.theme.InkBlue
import com.voiceguard.app.ui.theme.PaperBright
import com.voiceguard.app.ui.theme.Tomato

@Composable
fun HomeScreen(
  isListening: Boolean,
  isAnalyzingFile: Boolean,
  onStartListeningClick: () -> Unit,
  onAnalyzeFileClick: () -> Unit,
  onOpenLinkChecker: () -> Unit,
  onOpenPermissionsData: () -> Unit,
  onOpenLiveResult: () -> Unit,
  modifier: Modifier = Modifier
) {
  var revealed by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { revealed = true }
  val entrance by animateFloatAsState(
    targetValue = if (revealed) 1f else 0f,
    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
    label = "homeEntrance"
  )

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp, vertical = 18.dp)
      .graphicsLayer {
        alpha = entrance
        translationY = (1f - entrance) * 20.dp.toPx()
      },
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
          rotationX = (1f - entrance) * 22f
          cameraDistance = 16f * density
          transformOrigin = TransformOrigin(0.5f, 0f)
        },
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = InkBlue)
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(MaterialTheme.shapes.large)
      ) {
        SignalMotif(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .size(120.dp)
        )
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Box(
              modifier = Modifier
                .size(44.dp)
                .background(Tomato, RoundedCornerShape(14.dp)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = PaperBright,
                modifier = Modifier.size(24.dp)
              )
            }
            Text(
              text = "Fraud Shield",
              style = MaterialTheme.typography.headlineSmall,
              color = PaperBright
            )
          }

          Button(
            onClick = if (isListening) onOpenLiveResult else onStartListeningClick,
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp)
              .pressBounce(),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
              containerColor = Tomato,
              contentColor = PaperBright
            )
          ) {
            Icon(Icons.Default.GraphicEq, contentDescription = null)
            Spacer(modifier = Modifier.size(10.dp))
            Text(
              text = if (isListening) "Open active session" else "Start live listening",
              style = MaterialTheme.typography.titleSmall
            )
          }
        }
      }
    }

    OutlinedButton(
      onClick = onAnalyzeFileClick,
      enabled = !isAnalyzingFile,
      modifier = Modifier
        .fillMaxWidth()
        .height(52.dp)
        .pressBounce(enabled = !isAnalyzingFile),
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
      colors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.secondary
      )
    ) {
      Icon(Icons.Default.AudioFile, contentDescription = null)
      Spacer(modifier = Modifier.size(10.dp))
      Text(
        text = if (isAnalyzingFile) "Analyzing audio file…" else "Analyze a voice note or recording",
        style = MaterialTheme.typography.titleSmall
      )
    }

    OutlinedButton(
      onClick = onOpenLinkChecker,
      modifier = Modifier
        .fillMaxWidth()
        .height(52.dp)
        .pressBounce(),
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
      colors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.secondary
      )
    ) {
      Icon(Icons.Default.Link, contentDescription = null)
      Spacer(modifier = Modifier.size(10.dp))
      Text(
        text = "Check an SMS or phishing link",
        style = MaterialTheme.typography.titleSmall
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 2.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Default.Lock,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(14.dp)
      )
      Spacer(modifier = Modifier.size(6.dp))
      Text(
        text = "Audio is processed in memory by default.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}
