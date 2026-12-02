package com.voiceguard.app.ui.report

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.voiceguard.app.data.local.AnalysisRecordEntity
import com.voiceguard.app.report.ComplaintFormatter
import com.voiceguard.app.report.ReportInput
import com.voiceguard.app.report.ReportPdfExporter
import com.voiceguard.app.ui.components.pressBounce
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class PendingReportAction(
  val title: String,
  val description: String
) {
  OPEN_CYBERCRIME(
    title = "Open cybercrime.gov.in?",
    description = "VoiceGuard does not auto-submit complaints. Confirm to open the official National Cyber Crime Reporting Portal in your browser so you can review and submit manually."
  ),
  CALL_1930(
    title = "Open Dialer for 1930?",
    description = "Confirm to open your phone dialer with 1930 (India National Cyber Fraud Helpline). You will still press Call yourself."
  ),
  OPEN_CHAKSHU(
    title = "Open Sanchar Saathi (Chakshu)?",
    description = "Confirm to open the official DoT Sanchar Saathi Chakshu portal to report suspected fraud communication manually."
  )
}

@Composable
fun ReportScreen(
  record: AnalysisRecordEntity?,
  onCallerNumberChanged: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  if (record == null) {
    Column(
      modifier = modifier
        .fillMaxSize()
        .padding(24.dp),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Icon(
        imageVector = Icons.Default.Warning,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(48.dp)
      )
      Spacer(modifier = Modifier.size(12.dp))
      Text(
        text = "No analysis selected yet",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
      Text(
        text = "Run Live Listen, analyze an audio file, or select an item from History to prepare a scam complaint report.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    return
  }

  var callerInput by remember(record.id, record.timestampMillis) {
    mutableStateOf(record.callerNumber)
  }
  var pendingAction by remember { mutableStateOf<PendingReportAction?>(null) }

  val complaintText = remember(record, callerInput) {
    ComplaintFormatter.formatComplaint(
      ReportInput(
        callerNumber = callerInput,
        timestampMillis = record.timestampMillis,
        durationSeconds = record.durationSeconds,
        overallRiskPercent = (record.overallScore * 100).roundToInt().coerceIn(0, 99),
        aiVoicePercent = (record.aiProbability * 100).roundToInt().coerceIn(0, 99),
        riskLevel = record.riskLevel,
        matchedKeywords = record.matchedKeywordsList,
        transcript = record.transcript
      )
    )
  }

  pendingAction?.let { action ->
    AlertDialog(
      onDismissRequest = { pendingAction = null },
      title = { Text(action.title) },
      text = { Text(action.description) },
      confirmButton = {
        Button(
          onClick = {
            pendingAction = null
            when (action) {
              PendingReportAction.OPEN_CYBERCRIME ->
                launchBrowser(context, "https://cybercrime.gov.in")
              PendingReportAction.CALL_1930 ->
                launchDialer(context, "1930")
              PendingReportAction.OPEN_CHAKSHU ->
                launchBrowser(context, "https://sancharsaathi.gov.in/sfc/")
            }
          }
        ) {
          Text("Confirm & Continue")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingAction = null }) {
          Text("Cancel")
        }
      }
    )
  }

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
      Text(
        text = "Review all details below before copying, sharing, or submitting. VoiceGuard never files reports automatically.",
        modifier = Modifier.padding(12.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer
      )
    }

    OutlinedTextField(
      value = callerInput,
      onValueChange = {
        callerInput = it
        onCallerNumberChanged(it)
      },
      label = { Text("Suspected Caller Phone Number (optional)") },
      placeholder = { Text("+91 XXXXX XXXXX") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
      singleLine = true,
      modifier = Modifier.fillMaxWidth()
    )

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        Text(
          text = "Auto-Generated Complaint Preview",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
          text = complaintText,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      OutlinedButton(
        onClick = {
          val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          clipboard.setPrimaryClip(ClipData.newPlainText("VoiceGuard Complaint", complaintText))
          Toast.makeText(context, "Complaint copied to clipboard", Toast.LENGTH_SHORT).show()
        },
        modifier = Modifier
          .weight(1f)
          .pressBounce()
      ) {
        Icon(Icons.Default.ContentCopy, contentDescription = null)
        Spacer(modifier = Modifier.size(6.dp))
        Text("Copy Text")
      }

      OutlinedButton(
        onClick = {
          scope.launch {
            ReportPdfExporter.createReportPdfUri(context, complaintText)
              .onSuccess { uri ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "application/pdf"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_SUBJECT, "VoiceGuard Scam Call Report")
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Complaint PDF"))
              }
              .onFailure { err ->
                Toast.makeText(context, "PDF export failed: ${err.message}", Toast.LENGTH_LONG).show()
              }
          }
        },
        modifier = Modifier
          .weight(1f)
          .pressBounce()
      ) {
        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
        Spacer(modifier = Modifier.size(6.dp))
        Text("Share PDF")
      }
    }

    Button(
      onClick = { pendingAction = PendingReportAction.CALL_1930 },
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce(),
      colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
    ) {
      Icon(Icons.Default.Call, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Call 1930 (Financial Fraud Helpline)")
    }

    Button(
      onClick = { pendingAction = PendingReportAction.OPEN_CYBERCRIME },
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce()
    ) {
      Icon(Icons.Default.OpenInBrowser, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Open cybercrime.gov.in")
    }

    OutlinedButton(
      onClick = { pendingAction = PendingReportAction.OPEN_CHAKSHU },
      modifier = Modifier
        .fillMaxWidth()
        .pressBounce()
    ) {
      Icon(Icons.Default.OpenInBrowser, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Open Sanchar Saathi (Chakshu)")
    }
  }
}

private fun launchBrowser(context: Context, url: String) {
  runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
  }.onFailure {
    Toast.makeText(context, "No browser found to open $url", Toast.LENGTH_SHORT).show()
  }
}

private fun launchDialer(context: Context, number: String) {
  runCatching {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
  }.onFailure {
    Toast.makeText(context, "Unable to open phone dialer", Toast.LENGTH_SHORT).show()
  }
}
