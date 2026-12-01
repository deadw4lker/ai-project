package com.voiceguard.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp)
          )
          Text(
            text = "VoiceGuard Fraud Shield",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
          )
        }
        Text(
          text = "Detect AI-cloned voices, English/Hindi scam scripts, and phishing SMS links before you share OTPs, money, or remote access.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer
        )
      }
    }

    Button(
      onClick = if (isListening) onOpenLiveResult else onStartListeningClick,
      modifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
    ) {
      Icon(Icons.Default.GraphicEq, contentDescription = null)
      Spacer(modifier = Modifier.size(10.dp))
      Text(
        text = if (isListening) "View Active Live Listen" else "Start Live Listening (Speakerphone)",
        style = MaterialTheme.typography.titleMedium
      )
    }

    OutlinedButton(
      onClick = onAnalyzeFileClick,
      enabled = !isAnalyzingFile,
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
    ) {
      Icon(Icons.Default.AudioFile, contentDescription = null)
      Spacer(modifier = Modifier.size(10.dp))
      Text(
        text = if (isAnalyzingFile) "Analyzing Audio File..." else "Analyze Audio File (Voice Note / Call)",
        style = MaterialTheme.typography.titleMedium
      )
    }

    OutlinedButton(
      onClick = onOpenLinkChecker,
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
    ) {
      Icon(Icons.Default.Link, contentDescription = null)
      Spacer(modifier = Modifier.size(10.dp))
      Text(
        text = "Check SMS / Phishing Link",
        style = MaterialTheme.typography.titleMedium
      )
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = "Android Call-Audio Reality & How It Works",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold
        )
        Text(
          text = "Android blocks apps from capturing the other party's raw voice stream directly during calls. Put calls on speakerphone for Live Listen, or share/pick saved voice notes & call recordings.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.Top
        ) {
          Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(20.dp)
          )
          Text(
            text = "On-device first: Audio and SMS checks run in memory by default. Server uploads only happen when enabled.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        TextButton(onClick = onOpenPermissionsData) {
          Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Manage Permissions & Data Controls")
        }
      }
    }
  }
}
