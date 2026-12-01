package com.voiceguard.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.voiceguard.app.data.prefs.UserSettings
import com.voiceguard.app.ui.components.LiveListenConsentDialog
import com.voiceguard.app.ui.history.HistoryScreen
import com.voiceguard.app.ui.home.HomeScreen
import com.voiceguard.app.ui.live.LiveResultScreen
import com.voiceguard.app.ui.report.ReportScreen
import com.voiceguard.app.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavigation() {
  val context = LocalContext.current
  val app = context.applicationContext as VoiceGuardApp
  val coordinator = app.container.sessionCoordinator
  val scope = rememberCoroutineScope()

  val backStack = rememberNavBackStack(HomeRoute)
  val currentRoute = backStack.lastOrNull() ?: HomeRoute

  val liveState by coordinator.liveState.collectAsStateWithLifecycle()
  val historyRecords by coordinator.historyRecords.collectAsStateWithLifecycle(initialValue = emptyList())
  val settings by coordinator.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
  val selectedReportRecord by coordinator.selectedReportRecord.collectAsStateWithLifecycle()

  var showConsentDialog by remember { mutableStateOf(false) }

  fun navigateTab(destination: NavKey) {
    if (currentRoute == destination) return
    backStack.clear()
    backStack.add(destination)
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions()
  ) { grants ->
    val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
    if (audioGranted) {
      coordinator.startLiveSession()
      navigateTab(LiveResultRoute)
    } else {
      Toast.makeText(
        context,
        "Microphone permission is required for Live Listen mode.",
        Toast.LENGTH_LONG
      ).show()
    }
  }

  val filePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      coordinator.analyzeAudioFile(uri)
      navigateTab(LiveResultRoute)
    }
  }

  fun launchLiveListenWithChecks() {
    if (!settings.consentAccepted) {
      showConsentDialog = true
      return
    }
    val requiredPerms = buildList {
      add(Manifest.permission.RECORD_AUDIO)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
    val allGranted = requiredPerms.all { perm ->
      ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
    if (allGranted) {
      coordinator.startLiveSession()
      navigateTab(LiveResultRoute)
    } else {
      permissionLauncher.launch(requiredPerms.toTypedArray())
    }
  }

  if (showConsentDialog) {
    LiveListenConsentDialog(
      uploadToServerEnabled = settings.uploadToServer,
      storeRecordingsEnabled = settings.storeRecordings,
      onAccept = {
        showConsentDialog = false
        scope.launch {
          coordinator.setConsentAccepted(true)
          val requiredPerms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              add(Manifest.permission.POST_NOTIFICATIONS)
            }
          }
          permissionLauncher.launch(requiredPerms.toTypedArray())
        }
      },
      onDismiss = { showConsentDialog = false }
    )
  }

  Scaffold(
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          val title = when (currentRoute) {
            HomeRoute -> "VoiceGuard"
            LiveResultRoute -> "Live Analysis"
            ReportRoute -> "Report Helper"
            HistoryRoute -> "Analysis History"
            SettingsRoute -> "Privacy & Settings"
            else -> "VoiceGuard"
          }
          Text(title)
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.onSurface
        )
      )
    },
    bottomBar = {
      NavigationBar {
        NavigationBarItem(
          selected = currentRoute == HomeRoute,
          onClick = { navigateTab(HomeRoute) },
          icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
          label = { Text("Home") }
        )
        NavigationBarItem(
          selected = currentRoute == LiveResultRoute,
          onClick = { navigateTab(LiveResultRoute) },
          icon = { Icon(Icons.Default.GraphicEq, contentDescription = "Live") },
          label = { Text("Live") }
        )
        NavigationBarItem(
          selected = currentRoute == ReportRoute,
          onClick = {
            coordinator.prepareReportFromCurrentSession()
            navigateTab(ReportRoute)
          },
          icon = { Icon(Icons.Default.Report, contentDescription = "Report") },
          label = { Text("Report") }
        )
        NavigationBarItem(
          selected = currentRoute == HistoryRoute,
          onClick = { navigateTab(HistoryRoute) },
          icon = { Icon(Icons.Default.History, contentDescription = "History") },
          label = { Text("History") }
        )
        NavigationBarItem(
          selected = currentRoute == SettingsRoute,
          onClick = { navigateTab(SettingsRoute) },
          icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
          label = { Text("Settings") }
        )
      }
    }
  ) { innerPadding ->
    NavDisplay(
      modifier = Modifier.padding(innerPadding),
      backStack = backStack,
      onBack = { backStack.removeLastOrNull() },
      entryProvider = entryProvider {
        entry<HomeRoute> {
          HomeScreen(
            isListening = liveState.isListening,
            isAnalyzingFile = liveState.isAnalyzingFile,
            onStartListeningClick = { launchLiveListenWithChecks() },
            onAnalyzeFileClick = {
              filePickerLauncher.launch(arrayOf("audio/*"))
            },
            onOpenLiveResult = { navigateTab(LiveResultRoute) }
          )
        }
        entry<LiveResultRoute> {
          LiveResultScreen(
            state = liveState,
            onStartListening = { launchLiveListenWithChecks() },
            onStopListening = { coordinator.stopLiveSession() },
            onSimulateDummyChunk = { coordinator.runSamplePreviewCheck() },
            onTranscriptEdited = { coordinator.updateManualTranscriptAndRescore(it) },
            onOpenReport = {
              coordinator.prepareReportFromCurrentSession()
              navigateTab(ReportRoute)
            }
          )
        }
        entry<ReportRoute> {
          ReportScreen(
            record = selectedReportRecord,
            onCallerNumberChanged = { coordinator.updateReportCallerNumber(it) }
          )
        }
        entry<HistoryRoute> {
          HistoryScreen(
            records = historyRecords,
            onOpenReport = { record ->
              coordinator.selectRecordForReport(record)
              navigateTab(ReportRoute)
            },
            onDeleteRecord = { coordinator.deleteHistoryRecord(it) },
            onDeleteAll = { coordinator.deleteAllHistory() }
          )
        }
        entry<SettingsRoute> {
          SettingsScreen(
            settings = settings,
            onSaveServerUrl = { url -> scope.launch { coordinator.setServerUrl(url) } },
            onTestConnection = { url -> coordinator.testBackendConnection(url) },
            onToggleStoreRecordings = { enabled ->
              scope.launch { coordinator.setStoreRecordings(enabled) }
            },
            onToggleUploadToServer = { enabled ->
              scope.launch { coordinator.setUploadToServer(enabled) }
            },
            onSelectLanguage = { lang ->
              scope.launch { coordinator.setSpeechLanguage(lang) }
            },
            onClearAllData = { coordinator.clearAllAppData() }
          )
        }
      }
    )
  }
}
