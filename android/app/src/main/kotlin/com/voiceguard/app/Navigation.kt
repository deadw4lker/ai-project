package com.voiceguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.voiceguard.app.permissions.PermissionRationaleSpec
import com.voiceguard.app.permissions.PermissionSpecs
import com.voiceguard.app.ui.components.LiveListenConsentDialog
import com.voiceguard.app.ui.history.HistoryScreen
import com.voiceguard.app.ui.home.HomeScreen
import com.voiceguard.app.ui.live.LiveResultScreen
import com.voiceguard.app.ui.permissions.PermissionRationaleDialog
import com.voiceguard.app.ui.permissions.PermissionsDataScreen
import com.voiceguard.app.ui.recordings.RecordingDetailsScreen
import com.voiceguard.app.ui.report.ReportScreen
import com.voiceguard.app.ui.settings.SettingsScreen
import com.voiceguard.app.ui.sms.LinkCheckerScreen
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
  val linkState by coordinator.linkState.collectAsStateWithLifecycle()
  val shareOpenCounter by coordinator.openLinkCheckerEvent.collectAsStateWithLifecycle()
  val liveListenFlowCounter by coordinator.openLiveListenFlowEvent.collectAsStateWithLifecycle()
  val recordingDetailsCounter by coordinator.openRecordingDetailsEvent.collectAsStateWithLifecycle()
  val selectedRecordingRecord by coordinator.selectedRecordingRecord.collectAsStateWithLifecycle()
  val historyRecords by coordinator.historyRecords.collectAsStateWithLifecycle(initialValue = emptyList())
  val settings by coordinator.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
  val selectedReportRecord by coordinator.selectedReportRecord.collectAsStateWithLifecycle()

  var showConsentDialog by remember { mutableStateOf(false) }
  var pendingRationaleSpec by remember { mutableStateOf<PermissionRationaleSpec?>(null) }
  var pendingStartListenAfterPerm by remember { mutableStateOf(false) }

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
    if (pendingStartListenAfterPerm) {
      pendingStartListenAfterPerm = false
      if (audioGranted) {
        coordinator.startLiveSession()
        navigateTab(LiveResultRoute)
      } else {
        Toast.makeText(
          context,
          "Microphone denied — reduced mode: File Analysis & Link Checker remain available.",
          Toast.LENGTH_LONG
        ).show()
      }
    }
    if (grants[Manifest.permission.READ_CONTACTS] == false) {
      Toast.makeText(
        context,
        "Contacts denied — reduced mode treats incoming calls as unverified.",
        Toast.LENGTH_LONG
      ).show()
    }
  }

  val callRoleLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
      Toast.makeText(context, "Call Screening role enabled.", Toast.LENGTH_SHORT).show()
    } else {
      Toast.makeText(
        context,
        "Call Screening role not granted — reduced mode: Live Listen & File Analysis still work.",
        Toast.LENGTH_LONG
      ).show()
    }
  }

  val folderPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
      }
      coordinator.onRecordingsFolderPicked(uri)
      Toast.makeText(context, "Call recordings folder saved.", Toast.LENGTH_SHORT).show()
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
    if (!PermissionSpecs.isMicrophoneGranted(context)) {
      pendingStartListenAfterPerm = true
      pendingRationaleSpec = PermissionSpecs.microphone
      return
    }
    coordinator.startLiveSession()
    navigateTab(LiveResultRoute)
  }

  LaunchedEffect(shareOpenCounter) {
    if (shareOpenCounter > 0) {
      navigateTab(LinkCheckRoute)
    }
  }

  LaunchedEffect(liveListenFlowCounter) {
    if (liveListenFlowCounter > 0) {
      launchLiveListenWithChecks()
    }
  }

  LaunchedEffect(recordingDetailsCounter) {
    if (recordingDetailsCounter > 0) {
      navigateTab(RecordingDetailsRoute)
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
          if (!PermissionSpecs.isMicrophoneGranted(context)) {
            pendingStartListenAfterPerm = true
            pendingRationaleSpec = PermissionSpecs.microphone
          } else {
            coordinator.startLiveSession()
            navigateTab(LiveResultRoute)
          }
        }
      },
      onDismiss = { showConsentDialog = false }
    )
  }

  pendingRationaleSpec?.let { spec ->
    PermissionRationaleDialog(
      spec = spec,
      onContinue = {
        pendingRationaleSpec = null
        val perms = buildList {
          add(Manifest.permission.RECORD_AUDIO)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
          }
        }
        permissionLauncher.launch(perms.toTypedArray())
      },
      onDismiss = {
        pendingRationaleSpec = null
        pendingStartListenAfterPerm = false
      }
    )
  }

  val navItemColors = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.primary,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.secondary,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
  )

  Scaffold(
    topBar = {
      Column {
        TopAppBar(
          title = {
            val title = when (currentRoute) {
              HomeRoute -> "VoiceGuard"
              LiveResultRoute -> "Live Analysis"
              LinkCheckRoute -> "SMS & Link Check"
              ReportRoute -> "Report Helper"
              HistoryRoute -> "History"
              SettingsRoute -> "Privacy & Settings"
              PermissionsDataRoute -> "Permissions & Data"
              RecordingDetailsRoute -> "Recording Verdict"
              else -> "VoiceGuard"
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primary)
              )
              Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
              )
            }
          },
          actions = {
            IconButton(onClick = { navigateTab(SettingsRoute) }) {
              Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Settings",
                tint = MaterialTheme.colorScheme.secondary
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
          )
        )
        HorizontalDivider(
          thickness = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
      }
    },
    bottomBar = {
      Column {
        HorizontalDivider(
          thickness = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
        NavigationBar(
          containerColor = MaterialTheme.colorScheme.surface,
          tonalElevation = 0.dp
        ) {
          NavigationBarItem(
            selected = currentRoute == HomeRoute,
            onClick = { navigateTab(HomeRoute) },
            icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
            label = { Text("Home") },
            colors = navItemColors
          )
          NavigationBarItem(
            selected = currentRoute == LiveResultRoute,
            onClick = { navigateTab(LiveResultRoute) },
            icon = { Icon(Icons.Default.GraphicEq, contentDescription = "Live") },
            label = { Text("Live") },
            colors = navItemColors
          )
          NavigationBarItem(
            selected = currentRoute == LinkCheckRoute,
            onClick = { navigateTab(LinkCheckRoute) },
            icon = { Icon(Icons.Default.Link, contentDescription = "Links") },
            label = { Text("Links") },
            colors = navItemColors
          )
          NavigationBarItem(
            selected = currentRoute == ReportRoute,
            onClick = {
              coordinator.prepareReportFromCurrentSession()
              navigateTab(ReportRoute)
            },
            icon = { Icon(Icons.Default.Report, contentDescription = "Report") },
            label = { Text("Report") },
            colors = navItemColors
          )
          NavigationBarItem(
            selected = currentRoute == HistoryRoute,
            onClick = { navigateTab(HistoryRoute) },
            icon = { Icon(Icons.Default.History, contentDescription = "History") },
            label = { Text("History") },
            colors = navItemColors
          )
        }
      }
    }
  ) { innerPadding ->
    NavDisplay(
      modifier = Modifier.padding(innerPadding),
      backStack = backStack,
      onBack = { backStack.removeLastOrNull() },
      transitionSpec = {
        (
          fadeIn(animationSpec = tween(240, delayMillis = 30)) +
            slideInVertically(animationSpec = tween(280)) { it / 14 } +
            scaleIn(animationSpec = tween(280), initialScale = 0.985f)
          ).togetherWith(fadeOut(animationSpec = tween(140)))
      },
      popTransitionSpec = {
        (
          fadeIn(animationSpec = tween(240, delayMillis = 30)) +
            slideInVertically(animationSpec = tween(280)) { it / 14 } +
            scaleIn(animationSpec = tween(280), initialScale = 0.985f)
          ).togetherWith(fadeOut(animationSpec = tween(140)))
      },
      entryProvider = entryProvider {
        entry<HomeRoute> {
          HomeScreen(
            isListening = liveState.isListening,
            isAnalyzingFile = liveState.isAnalyzingFile,
            onStartListeningClick = { launchLiveListenWithChecks() },
            onAnalyzeFileClick = { filePickerLauncher.launch(arrayOf("audio/*")) },
            onOpenLinkChecker = { navigateTab(LinkCheckRoute) },
            onOpenPermissionsData = { navigateTab(PermissionsDataRoute) },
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
        entry<LinkCheckRoute> {
          LinkCheckerScreen(
            state = linkState,
            uploadToServerEnabled = settings.uploadToServer,
            onSenderChanged = { coordinator.updateLinkSenderInput(it) },
            onMessageChanged = { coordinator.updateLinkMessageInput(it) },
            onAnalyze = { sender, body -> coordinator.analyzeSmsOrLink(sender, body) },
            onReportThis = { result ->
              coordinator.prepareReportFromLinkResult(result)
              navigateTab(ReportRoute)
            },
            onOpenPermissionsData = { navigateTab(PermissionsDataRoute) }
          )
        }
        entry<RecordingDetailsRoute> {
          RecordingDetailsScreen(
            record = selectedRecordingRecord,
            onOpenReportHelper = { rec ->
              coordinator.selectRecordForReport(rec)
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
              if (record.sourceType == "AUTO_RECORDING" || record.sourceType == "SHARED_RECORDING") {
                coordinator.openRecordingDetails(record)
              } else {
                coordinator.selectRecordForReport(record)
                navigateTab(ReportRoute)
              }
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
            onToggleBlockHighRiskCalls = { enabled ->
              scope.launch { coordinator.setBlockHighRiskCalls(enabled) }
            },
            onToggleRequireHttps = { enabled ->
              scope.launch { coordinator.setRequireHttpsOnly(enabled) }
            },
            onSaveCertPin = { pin ->
              scope.launch { coordinator.setCertPinSha256(pin) }
            },
            onSelectLanguage = { lang ->
              scope.launch { coordinator.setSpeechLanguage(lang) }
            },
            onPickRecordingsFolder = { folderPickerLauncher.launch(null) },
            onScanRecordingsNow = {
              coordinator.scanRecordingsFolderNow()
              Toast.makeText(context, "Scanning call recordings folder...", Toast.LENGTH_SHORT).show()
            },
            onToggleAutoAnalyzeRecordings = { enabled, consent ->
              scope.launch { coordinator.setAutoAnalyzeRecordings(enabled, consent) }
            },
            onOpenPermissionsData = { navigateTab(PermissionsDataRoute) },
            onClearAllData = { coordinator.clearAllAppData() }
          )
        }
        entry<PermissionsDataRoute> {
          PermissionsDataScreen(
            settings = settings,
            onRequestRuntimePermissions = { perms -> permissionLauncher.launch(perms) },
            onRequestCallScreeningRole = {
              val intent = PermissionSpecs.createCallScreeningRoleIntent(context)
              if (intent != null) {
                callRoleLauncher.launch(intent)
              } else {
                Toast.makeText(
                  context,
                  "Call Screening role requires Android 10+ and is unavailable on this device.",
                  Toast.LENGTH_LONG
                ).show()
              }
            },
            onToggleWarnUnknownCallers = { enabled ->
              scope.launch { coordinator.setWarnUnknownCallers(enabled) }
            },
            onToggleHighRiskOverlay = { enabled ->
              scope.launch { coordinator.setHighRiskOverlayEnabled(enabled) }
            },
            onToggleNotificationScan = { enabled ->
              scope.launch { coordinator.setNotificationScanEnabled(enabled) }
            },
            onToggleDirectSmsScan = { enabled ->
              scope.launch { coordinator.setSmsReceiverEnabled(enabled) }
            },
            onToggleUploadToServer = { enabled ->
              scope.launch { coordinator.setUploadToServer(enabled) }
            },
            onToggleStoreRecordings = { enabled ->
              scope.launch { coordinator.setStoreRecordings(enabled) }
            }
          )
        }
      }
    )
  }
}
