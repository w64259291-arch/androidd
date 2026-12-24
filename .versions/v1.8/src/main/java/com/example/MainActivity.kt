package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.screens.CleanupScreen
import com.example.ui.screens.DocumentReaderScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OidoBtTheme

private enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    HOME("Inicio", Icons.Filled.Headphones, Icons.Outlined.Headphones, "tab_home"),
    CLEANUP("Limpieza", Icons.Filled.CleaningServices, Icons.Outlined.CleaningServices, "tab_cleanup"),
    SETTINGS("Ajustes", Icons.Filled.Tune, Icons.Outlined.Tune, "tab_settings"),
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OidoBtTheme {
                OidoBtRootApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OidoBtRootApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val docReaderState by viewModel.docReaderState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    var showDocumentReader by rememberSaveable { mutableStateOf(false) }

    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            results[Manifest.permission.BLUETOOTH_CONNECT]
                ?: (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT,
                ) == PackageManager.PERMISSION_GRANTED)
        } else {
            true
        }
        viewModel.refreshPermissionsAndStorage(bluetoothConnectGranted = btGranted)
    }

    val callScreeningRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshPermissionsAndStorage()
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        viewModel.onSafTreeSelected(uri)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        viewModel.loadDocumentUri(uri)
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CONTACTS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_CONTACTS)
            }
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_PHONE_STATE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        if (needed.isNotEmpty()) {
            runtimePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndStorage()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showDocumentReader) {
        DocumentReaderScreen(
            readerState = docReaderState,
            serviceEnabled = uiState.settings.serviceEnabled,
            isWhatsAppMuted = uiState.settings.muteWhatsAppNotifications,
            onToggleMuteWhatsApp = viewModel::setMuteWhatsAppNotifications,
            onBack = { showDocumentReader = false },
            onPickDocument = {
                documentPickerLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/msword",
                        "text/plain",
                        "text/*",
                    ),
                )
            },
            onTextChanged = { viewModel.updateDocumentText(it) },
            onPasteText = { pasted ->
                viewModel.updateDocumentText(pasted, title = "Texto pegado")
            },
            onClearDocument = viewModel::clearDocument,
            onTogglePlayPause = viewModel::toggleDocumentPlayPause,
            onStop = viewModel::stopDocumentPlayback,
            onSkipPrevious = viewModel::skipDocumentPrevious,
            onSkipNext = viewModel::skipDocumentNext,
            onJumpToChunk = viewModel::jumpDocumentChunk,
            onSpeechRateChange = viewModel::setDocumentSpeechRate,
            onDismissError = viewModel::dismissDocumentError,
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (currentTab) {
                                AppTab.HOME -> "OídoBT"
                                AppTab.CLEANUP -> "Limpieza diaria"
                                AppTab.SETTINGS -> "Ajustes de audio"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                    ) {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets(0, 0, 0, 0),
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 0.5.dp,
                        )
                        Text(
                            text = stringResource(R.string.app_version_footer, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("app_version_footer"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                when (currentTab) {
                    AppTab.HOME -> HomeScreen(
                        state = uiState,
                        docReaderState = docReaderState,
                        onToggleService = viewModel::setServiceEnabled,
                        onToggleOnlyBluetooth = viewModel::setOnlyWhenBluetoothConnected,
                        onOpenNotificationAccess = {
                            context.startActivity(viewModel.buildNotificationAccessIntent())
                        },
                        onOpenAllFilesAccess = {
                            context.startActivity(viewModel.buildAllFilesAccessIntent())
                        },
                        onPickSafFolder = { safFolderLauncher.launch(null) },
                        onRequestCallScreeningRole = {
                            viewModel.buildCallScreeningRoleIntent()?.let { intent ->
                                callScreeningRoleLauncher.launch(intent)
                            }
                        },
                        onOpenUsageAccessSettings = {
                            context.startActivity(viewModel.buildUsageAccessSettingsIntent())
                        },
                        onTestTts = viewModel::testTextToSpeech,
                        onStopPlayback = viewModel::stopPlayback,
                        onFlushPendingNow = viewModel::flushPendingNow,
                        onClearPending = viewModel::clearPendingQueue,
                        onClearLog = viewModel::clearActivityLog,
                        onNavigateToCleanup = { currentTab = AppTab.CLEANUP },
                        onOpenDocumentReader = { showDocumentReader = true },
                        onSimulateEvent = viewModel::simulateIncomingEvent,
                        modifier = Modifier.weight(1f),
                    )

                    AppTab.CLEANUP -> CleanupScreen(
                        state = uiState,
                        onToggleAutoCleanup = viewModel::setAutoCleanupEnabled,
                        onSelectRetentionHours = viewModel::setCleanupRetentionHours,
                        onRunCleanupNow = viewModel::runCleanupNow,
                        onRescanStorage = viewModel::scanStorage,
                        onOpenAllFilesAccess = {
                            context.startActivity(viewModel.buildAllFilesAccessIntent())
                        },
                        onPickSafFolder = { safFolderLauncher.launch(null) },
                        onPlayVoiceNote = viewModel::playVoiceNoteItem,
                        onStopPlayback = viewModel::stopPlayback,
                        onDismissBanner = viewModel::dismissCleanupBanner,
                        modifier = Modifier.weight(1f),
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        state = uiState,
                        onToggleOnlyBluetooth = viewModel::setOnlyWhenBluetoothConnected,
                        onToggleReadPendingBt = viewModel::setReadPendingOnBluetoothConnect,
                        onToggleAnnounceCalls = viewModel::setAnnounceIncomingCalls,
                        onToggleReadText = viewModel::setReadTextMessages,
                        onTogglePlayVoiceNotes = viewModel::setPlayVoiceNotes,
                        onToggleVoiceFallback = viewModel::setAnnounceVoiceNoteFallback,
                        onToggleAnnounceSender = viewModel::setAnnounceSenderName,
                        onToggleStopOnWhatsAppOpen = viewModel::setStopReadingWhenWhatsAppOpens,
                        onOpenUsageAccessSettings = {
                            context.startActivity(viewModel.buildUsageAccessSettingsIntent())
                        },
                        onSpeechRateChange = viewModel::setSpeechRate,
                        onWaitTimeoutChange = viewModel::setVoiceNoteWaitTimeoutSeconds,
                        onTestTts = viewModel::testTextToSpeech,
                        onOpenBatterySettings = {
                            context.startActivity(viewModel.buildBatteryOptimizationSettingsIntent())
                        },
                        updateState = updateState,
                        onCheckForUpdates = viewModel::checkForUpdates,
                        onDownloadUpdate = viewModel::downloadUpdate,
                        onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                        onInstallUpdate = viewModel::installDownloadedUpdate,
                        onOpenUnknownSourcesSettings = {
                            context.startActivity(viewModel.buildUnknownSourcesIntent())
                        },
                        onDismissUpdateMessage = viewModel::dismissUpdateMessage,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
