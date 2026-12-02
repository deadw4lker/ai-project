package com.voiceguard.app.ui.sms

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voiceguard.app.sms.LinkVerdict
import com.voiceguard.app.sms.SmsLinkAnalysisResult
import com.voiceguard.app.ui.components.pressBounce
import com.voiceguard.app.ui.theme.RiskHighColor
import com.voiceguard.app.ui.theme.RiskHighContainer
import com.voiceguard.app.ui.theme.RiskLowColor
import com.voiceguard.app.ui.theme.RiskLowContainer
import com.voiceguard.app.ui.theme.RiskMediumColor
import com.voiceguard.app.ui.theme.RiskMediumContainer

data class LinkCheckerUiState(
  val senderInput: String = "",
  val messageInput: String = "",
  val isInspectingRemote: Boolean = false,
  val result: SmsLinkAnalysisResult? = null,
  val statusMessage: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkCheckerScreen(
  state: LinkCheckerUiState,
  uploadToServerEnabled: Boolean,
  onSenderChanged: (String) -> Unit,
  onMessageChanged: (String) -> Unit,
  onAnalyze: (sender: String, text: String) -> Unit,
  onReportThis: (SmsLinkAnalysisResult) -> Unit,
  onOpenPermissionsData: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
      Row(
        modifier = Modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Default.Shield, contentDescription = null)
        Text(
          text = "Share any SMS/WhatsApp message to VoiceGuard, tap Check Clipboard, or paste below. Links are NEVER opened automatically.",
          style = MaterialTheme.typography.bodySmall
        )
      }
    }

    OutlinedTextField(
      value = state.senderInput,
      onValueChange = onSenderChanged,
      label = { Text("Sender ID or Phone Number (optional)") },
      placeholder = { Text("e.g. AX-SBIBNK or +91 98XXXXXX10") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth()
    )

    OutlinedTextField(
      value = state.messageInput,
      onValueChange = onMessageChanged,
      label = { Text("Suspicious SMS / Message / URL") },
      placeholder = { Text("Paste message or link (e.g. bit.ly/kyc-sbi-update)") },
      minLines = 3,
      modifier = Modifier.fillMaxWidth()
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      OutlinedButton(
        onClick = {
          val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
          if (clipText.isBlank()) {
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
          } else {
            onMessageChanged(clipText)
            onAnalyze(state.senderInput, clipText)
          }
        },
        modifier = Modifier
          .weight(1f)
          .pressBounce()
      ) {
        Icon(Icons.Default.ContentPaste, contentDescription = null)
        Spacer(modifier = Modifier.size(6.dp))
        Text("Check Clipboard")
      }

      Button(
        onClick = { onAnalyze(state.senderInput, state.messageInput) },
        enabled = state.messageInput.isNotBlank() && !state.isInspectingRemote,
        modifier = Modifier
          .weight(1f)
          .pressBounce(
            enabled = state.messageInput.isNotBlank() && !state.isInspectingRemote
          )
      ) {
        Icon(Icons.Default.Link, contentDescription = null)
        Spacer(modifier = Modifier.size(6.dp))
        Text("Analyze")
      }
    }

    if (state.isInspectingRemote) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    state.statusMessage?.let { msg ->
      Text(
        text = msg,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }

    state.result?.let { res ->
      val (fg, bg) = when (res.verdict) {
        LinkVerdict.DANGEROUS -> RiskHighColor to RiskHighContainer
        LinkVerdict.SUSPICIOUS -> RiskMediumColor to RiskMediumContainer
        LinkVerdict.SAFE -> RiskLowColor to RiskLowContainer
      }

      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Surface(color = bg, shape = MaterialTheme.shapes.medium) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = if (res.verdict == LinkVerdict.SAFE) Icons.Default.Security else Icons.Default.Warning,
                  contentDescription = null,
                  tint = fg,
                  modifier = Modifier.size(18.dp)
                )
                Text(
                  text = "${res.verdict.name} (${res.overallPercent}%)",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = fg
                )
              }
            }
            Text(
              text = res.category.displayName,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary
            )
          }

          Text(
            text = "Sender Trust: ${res.senderTrust.label}" +
              (res.senderHashPreview?.let { " (hash: $it…)" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          if (res.urls.isNotEmpty()) {
            Text(
              text = "Detected Links (read-only, not clickable):",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold
            )
            res.urls.forEach { finding ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  SelectionContainer {
                    Text(
                      text = "Expanded: ${finding.expandedUrl}",
                      style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                  }
                  if (finding.originalUrl != finding.expandedUrl) {
                    Text(
                      text = "Original: ${finding.originalUrl}",
                      style = MaterialTheme.typography.labelSmall
                    )
                  }
                  finding.safeBrowsingThreat?.let { threat ->
                    Text(
                      text = "Safe Browsing Flag: $threat",
                      style = MaterialTheme.typography.labelSmall,
                      color = RiskHighColor,
                      fontWeight = FontWeight.Bold
                    )
                  }
                  finding.sslValid?.let { valid ->
                    Text(
                      text = "TLS Certificate: ${if (valid) "Valid" else "Invalid / Unverified"}",
                      style = MaterialTheme.typography.labelSmall
                    )
                  }
                }
              }
            }
          }

          if (res.matchedKeywords.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              res.matchedKeywords.forEach { kw ->
                AssistChip(onClick = {}, label = { Text(kw) })
              }
            }
          }

          Text(
            text = "Why flagged:",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
          )
          res.reasons.forEach { reason ->
            Text("• $reason", style = MaterialTheme.typography.bodySmall)
          }

          res.advisoryExplanation?.let { advisory ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHighest,
              shape = MaterialTheme.shapes.small
            ) {
              Text(
                text = "Advisory AI Explanation (verify independently): $advisory",
                modifier = Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall
              )
            }
          }

          Text(
            text = "Safety Advice: ${res.safetyAdvice}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
          )
          Text(
            text = res.disclaimer,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          if (res.verdict != LinkVerdict.SAFE) {
            Button(
              onClick = { onReportThis(res) },
              modifier = Modifier
                .fillMaxWidth()
                .pressBounce(),
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
              Icon(Icons.Default.Report, contentDescription = null)
              Spacer(modifier = Modifier.size(8.dp))
              Text("Report This Message / Link")
            }
          }
        }
      }
    }

    OutlinedButton(
      onClick = onOpenPermissionsData,
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce()
    ) {
      Text(
        if (uploadToServerEnabled) {
          "Permissions & Data (Server link expansion ON)"
        } else {
          "Permissions & Data (Local rules only — Upload OFF)"
        }
      )
    }
  }
}
