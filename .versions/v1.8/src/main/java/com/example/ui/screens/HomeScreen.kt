package com.example.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AudioEventLog
import com.example.data.EventOutcome
import com.example.data.MessageKind
import com.example.data.PlaybackStatus
import com.example.reader.DocumentReaderState
import com.example.ui.MainUiState
import com.example.ui.SimulationKind
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.BluetoothBlueContainer
import com.example.ui.theme.BluetoothBlueOnContainer
import com.example.ui.theme.OrangeButtonBg
import com.example.ui.theme.OrangeButtonContent
import com.example.ui.theme.SpeakerPurple
import com.example.ui.theme.SpeakerPurpleContainer
import com.example.ui.theme.SpeakerPurpleOnContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

@Composable
fun HomeScreen(
    state: MainUiState,
    docReaderState: DocumentReaderState,
    onToggleService: (Boolean) -> Unit,
    onToggleOnlyBluetooth: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onTestTts: () -> Unit,
    onStopPlayback: () -> Unit,
    onFlushPendingNow: () -> Unit,
    onClearPending: () -> Unit,
    onClearLog: () -> Unit,
    onNavigateToCleanup: () -> Unit,
    onOpenDocumentReader: () -> Unit,
    onSimulateEvent: (sender: String, body: String, kind: SimulationKind, delaySeconds: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReady = state.permissions.notificationListenerGranted &&
        state.permissions.hasAnyVoiceNoteStorageAccess
    val isServiceEnabled = state.settings.serviceEnabled
    var showSimulatorDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isServiceEnabled) {
        if (!isServiceEnabled) {
            showSimulatorDialog = false
        }
    }

    if (showSimulatorDialog && isServiceEnabled) {
        SimulateWhatsAppDialog(
            onDismiss = { showSimulatorDialog = false },
            onRunSimulation = { sender, body, kind, delaySec ->
                showSimulatorDialog = false
                onSimulateEvent(sender, body, kind, delaySec)
            },
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                BluetoothHeroCard(
                    state = state,
                    onToggleService = onToggleService,
                    onStopPlayback = onStopPlayback,
                )
            }

            item {
                AudioRoutingSwitchesCard(
                    onlyWhenBluetooth = state.settings.onlyWhenBluetoothConnected,
                    serviceEnabled = isServiceEnabled,
                    onToggleOnlyBluetooth = onToggleOnlyBluetooth,
                )
            }

            if (!isReady) {
                item {
                    PermissionsSetupCard(
                        enabled = isServiceEnabled,
                        notificationGranted = state.permissions.notificationListenerGranted,
                        allFilesGranted = state.permissions.allFilesAccessGranted,
                        safGranted = state.permissions.safFolderGranted,
                        onOpenNotificationAccess = onOpenNotificationAccess,
                        onOpenAllFilesAccess = onOpenAllFilesAccess,
                        onPickSafFolder = onPickSafFolder,
                    )
                }
            } else {
                item {
                    ReadyCompactBanner(
                        enabled = isServiceEnabled,
                        allFilesGranted = state.permissions.allFilesAccessGranted,
                        scanCount = state.scanStats.totalFiles,
                        autoCleanupEnabled = state.settings.autoCleanupEnabled,
                        onNavigateToCleanup = onNavigateToCleanup,
                    )
                }
            }

            if (!state.permissions.callScreeningRoleGranted) {
                item {
                    CallScreeningPermissionBanner(
                        enabled = isServiceEnabled,
                        onActivate = onRequestCallScreeningRole,
                    )
                }
            }

            if (state.settings.stopReadingWhenWhatsAppOpens && !state.permissions.usageAccessGranted) {
                item {
                    UsageAccessPermissionBanner(
                        enabled = isServiceEnabled,
                        onActivate = onOpenUsageAccessSettings,
                    )
                }
            }

            if (isServiceEnabled &&
                state.settings.onlyWhenBluetoothConnected &&
                (state.pendingCount > 0 || state.pendingCountdownSec > 0)
            ) {
                item {
                    PendingQueueBanner(
                        pendingCount = state.pendingCount,
                        countdownSec = state.pendingCountdownSec,
                        btConnected = state.bluetoothState.isConnected,
                        onFlushNow = onFlushPendingNow,
                        onClearPending = onClearPending,
                    )
                }
            }

            item {
                QuickActionsRow(
                    enabled = isServiceEnabled,
                    onTestTts = onTestTts,
                    onOpenSimulator = { showSimulatorDialog = true },
                    simulationCountdownSec = state.simulationCountdownSec,
                )
            }

            item {
                Button(
                    onClick = onOpenDocumentReader,
                    enabled = isServiceEnabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrangeButtonBg,
                        contentColor = OrangeButtonContent,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("open_documents_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = when {
                            docReaderState.isPlaying -> "Leer documentos (Reproduciendo…)"
                            docReaderState.isPaused -> "Leer documentos (En pausa)"
                            else -> "Leer documentos"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isServiceEnabled) 1f else 0.42f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Actividad reciente",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (state.events.isNotEmpty()) {
                        TextButton(
                            onClick = onClearLog,
                            enabled = isServiceEnabled,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text("Limpiar historial")
                        }
                    }
                }
            }

            if (state.events.isEmpty()) {
                item {
                    Box(modifier = Modifier.alpha(if (isServiceEnabled) 1f else 0.42f)) {
                        EmptyActivityCard()
                    }
                }
            } else {
                items(state.events, key = { it.id }) { event ->
                    Box(modifier = Modifier.alpha(if (isServiceEnabled) 1f else 0.42f)) {
                        EventLogCard(event = event)
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothHeroCard(
    state: MainUiState,
    onToggleService: (Boolean) -> Unit,
    onStopPlayback: () -> Unit,
) {
    val isPowerOn = state.settings.serviceEnabled
    val activeBt = state.bluetoothState.isConnected && isPowerOn
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseRadius",
    )

    val gradientColors = if (isPowerOn) {
        listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.surface,
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
            MaterialTheme.colorScheme.surface,
        )
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradientColors))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier.size(62.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            if (activeBt) {
                                drawCircle(
                                    color = primaryColor.copy(alpha = 0.25f),
                                    radius = (size.minDimension / 2f) * pulseRadius,
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                                drawCircle(
                                    color = secondaryColor.copy(alpha = 0.16f),
                                    radius = (size.minDimension / 2f) * (0.5f + 0.3f * pulseRadius),
                                )
                            } else if (isPowerOn) {
                                drawCircle(
                                    color = primaryColor.copy(alpha = 0.16f),
                                    radius = size.minDimension / 2.2f,
                                )
                            } else {
                                drawCircle(
                                    color = Color.Gray.copy(alpha = 0.14f),
                                    radius = size.minDimension / 2.2f,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Filled.PowerSettingsNew,
                            contentDescription = "Interruptor general de encendido y apagado",
                            tint = if (isPowerOn) primaryColor else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(30.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isPowerOn) "Encendido" else "Apagado total",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                !isPowerOn ->
                                    "Todo desactivado · No leerá mensajes ni llamadas"
                                state.settings.muteWhatsAppNotifications ->
                                    "WhatsApp silenciado · Activo solo para llamadas"
                                state.bluetoothState.isConnected ->
                                    "${state.bluetoothState.deviceName ?: "Bluetooth"} conectado"
                                state.settings.onlyWhenBluetoothConnected ->
                                    "Modo solo audífonos Bluetooth activo"
                                else -> "Modo altavoz activo (sin audífonos)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                !isPowerOn -> MaterialTheme.colorScheme.error
                                state.settings.muteWhatsAppNotifications -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                Switch(
                    checked = isPowerOn,
                    onCheckedChange = onToggleService,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("master_service_switch"),
                )
            }

            AnimatedVisibility(visible = state.playbackStatus != PlaybackStatus.Idle) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = "Reproduciendo audio",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            val label = when (val st = state.playbackStatus) {
                                is PlaybackStatus.Speaking -> "Leyendo a ${st.sender}…"
                                is PlaybackStatus.WaitingForVoiceNote -> "Esperando .opus de ${st.sender}…"
                                is PlaybackStatus.PlayingVoiceNote -> "Reproduciendo nota de ${st.sender}"
                                PlaybackStatus.Idle -> ""
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onStopPlayback,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = "Detener reproducción",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioRoutingSwitchesCard(
    onlyWhenBluetooth: Boolean,
    serviceEnabled: Boolean,
    onToggleOnlyBluetooth: (Boolean) -> Unit,
) {
    val speakerEnabled = !onlyWhenBluetooth
    var speakerHoldProgress by remember { mutableFloatStateOf(0f) }
    var showSpeakerShortTapHint by remember { mutableStateOf(false) }
    var showEnableSpeakerDialog by remember { mutableStateOf(false) }

    var btHoldProgress by remember { mutableFloatStateOf(0f) }
    var showBtShortTapHint by remember { mutableStateOf(false) }
    var showDisableBtDialog by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(serviceEnabled) {
        if (!serviceEnabled) {
            speakerHoldProgress = 0f
            showSpeakerShortTapHint = false
            showEnableSpeakerDialog = false
            btHoldProgress = 0f
            showBtShortTapHint = false
            showDisableBtDialog = false
        }
    }

    LaunchedEffect(speakerEnabled) {
        if (speakerEnabled) {
            speakerHoldProgress = 0f
            showSpeakerShortTapHint = false
            showEnableSpeakerDialog = false
        }
    }

    LaunchedEffect(onlyWhenBluetooth) {
        if (!onlyWhenBluetooth) {
            btHoldProgress = 0f
            showBtShortTapHint = false
            showDisableBtDialog = false
        }
    }

    LaunchedEffect(showSpeakerShortTapHint) {
        if (showSpeakerShortTapHint) {
            delay(2200L)
            showSpeakerShortTapHint = false
        }
    }

    LaunchedEffect(showBtShortTapHint) {
        if (showBtShortTapHint) {
            delay(2200L)
            showBtShortTapHint = false
        }
    }

    if (showDisableBtDialog && serviceEnabled) {
        AlertDialog(
            onDismissRequest = { showDisableBtDialog = false },
            containerColor = BluetoothBlueContainer,
            iconContentColor = BluetoothBlue,
            titleContentColor = BluetoothBlueOnContainer,
            textContentColor = BluetoothBlueOnContainer.copy(alpha = 0.85f),
            icon = {
                Icon(
                    imageVector = Icons.Filled.Headphones,
                    contentDescription = null,
                    tint = BluetoothBlue,
                )
            },
            title = {
                Text(
                    text = "Vas a desactivar Bluetooth",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "Si aceptas, las notificaciones sonarán por el altavoz del celular aunque no tengas audífonos conectados.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisableBtDialog = false
                        onToggleOnlyBluetooth(false)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BluetoothBlue,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_disable_bt_button"),
                ) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisableBtDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = BluetoothBlueOnContainer),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_disable_bt_button"),
                ) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (showEnableSpeakerDialog && serviceEnabled) {
        AlertDialog(
            onDismissRequest = { showEnableSpeakerDialog = false },
            containerColor = SpeakerPurpleContainer,
            iconContentColor = SpeakerPurple,
            titleContentColor = SpeakerPurpleOnContainer,
            textContentColor = SpeakerPurpleOnContainer.copy(alpha = 0.85f),
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    tint = SpeakerPurple,
                )
            },
            title = {
                Text(
                    text = "Vas a activar Altavoz",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "Si aceptas, las notificaciones sonarán por el altavoz del celular aunque no tengas audífonos conectados.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEnableSpeakerDialog = false
                        onToggleOnlyBluetooth(false)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpeakerPurple,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_enable_speaker_button"),
                ) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEnableSpeakerDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = SpeakerPurpleOnContainer),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_enable_speaker_button"),
                ) {
                    Text("Cancelar")
                }
            },
        )
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (serviceEnabled) 1f else 0.42f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(speakerEnabled, serviceEnabled) {
                        if (!speakerEnabled && serviceEnabled) {
                            detectTapGestures(
                                onPress = {
                                    showSpeakerShortTapHint = false
                                    var activated = false
                                    val startMs = SystemClock.uptimeMillis()
                                    val holdJob = coroutineScope.launch {
                                        while (true) {
                                            val elapsed = SystemClock.uptimeMillis() - startMs
                                            speakerHoldProgress = (elapsed / 3000f).coerceIn(0f, 1f)
                                            if (elapsed >= 3000L) {
                                                activated = true
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                speakerHoldProgress = 0f
                                                showEnableSpeakerDialog = true
                                                break
                                            }
                                            delay(40L)
                                        }
                                    }
                                    val releasedNormally = tryAwaitRelease()
                                    holdJob.cancel()
                                    if (!activated) {
                                        val heldMs = SystemClock.uptimeMillis() - startMs
                                        speakerHoldProgress = 0f
                                        if (releasedNormally && heldMs < 2900L) {
                                            showSpeakerShortTapHint = true
                                        }
                                    }
                                },
                            )
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = if (speakerEnabled) {
                                SpeakerPurple
                            } else {
                                SpeakerPurple.copy(alpha = 0.72f)
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Notificaciones en altavoz",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    speakerEnabled ->
                                        "Suenan por el altavoz del celular · Toca para desactivar"
                                    speakerHoldProgress > 0f -> {
                                        val secsLeft = ceil((1f - speakerHoldProgress) * 3f).toInt().coerceIn(1, 3)
                                        "Manteniendo oprimido… ${secsLeft}s para activar"
                                    }
                                    showSpeakerShortTapHint ->
                                        "Mantén oprimido 3 segundos para activar"
                                    else ->
                                        "Mantén oprimido 3s para activar el altavoz"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (speakerHoldProgress > 0f || showSpeakerShortTapHint) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (speakerHoldProgress > 0f || showSpeakerShortTapHint) {
                                    SpeakerPurple
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = speakerEnabled,
                        enabled = serviceEnabled,
                        onCheckedChange = if (speakerEnabled && serviceEnabled) {
                            { onToggleOnlyBluetooth(true) }
                        } else {
                            null
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = SpeakerPurple,
                            checkedBorderColor = SpeakerPurple,
                            uncheckedThumbColor = SpeakerPurple,
                            uncheckedTrackColor = SpeakerPurpleContainer,
                            uncheckedBorderColor = SpeakerPurple.copy(alpha = 0.65f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("speaker_notifications_switch"),
                    )
                }

                if (speakerHoldProgress > 0f && !speakerEnabled) {
                    LinearProgressIndicator(
                        progress = { speakerHoldProgress },
                        color = SpeakerPurple,
                        trackColor = SpeakerPurpleContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(onlyWhenBluetooth, serviceEnabled) {
                        if (onlyWhenBluetooth && serviceEnabled) {
                            detectTapGestures(
                                onPress = {
                                    showBtShortTapHint = false
                                    var completed = false
                                    val startMs = SystemClock.uptimeMillis()
                                    val holdJob = coroutineScope.launch {
                                        while (true) {
                                            val elapsed = SystemClock.uptimeMillis() - startMs
                                            btHoldProgress = (elapsed / 3000f).coerceIn(0f, 1f)
                                            if (elapsed >= 3000L) {
                                                completed = true
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                btHoldProgress = 0f
                                                showDisableBtDialog = true
                                                break
                                            }
                                            delay(40L)
                                        }
                                    }
                                    val releasedNormally = tryAwaitRelease()
                                    holdJob.cancel()
                                    if (!completed) {
                                        val heldMs = SystemClock.uptimeMillis() - startMs
                                        btHoldProgress = 0f
                                        if (releasedNormally && heldMs < 2900L) {
                                            showBtShortTapHint = true
                                        }
                                    }
                                },
                            )
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = null,
                            tint = if (onlyWhenBluetooth) {
                                BluetoothBlue
                            } else {
                                BluetoothBlue.copy(alpha = 0.72f)
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Solo con audífonos Bluetooth",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    !onlyWhenBluetooth ->
                                        "Toca para activar modo solo audífonos Bluetooth"
                                    btHoldProgress > 0f -> {
                                        val secsLeft = ceil((1f - btHoldProgress) * 3f).toInt().coerceIn(1, 3)
                                        "Manteniendo oprimido… ${secsLeft}s para desactivar"
                                    }
                                    showBtShortTapHint ->
                                        "Mantén oprimido 3 segundos para desactivar"
                                    else ->
                                        "Lee solo con audífonos · Mantén 3s para desactivar"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (btHoldProgress > 0f || showBtShortTapHint) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (btHoldProgress > 0f || showBtShortTapHint) {
                                    BluetoothBlue
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = onlyWhenBluetooth,
                        enabled = serviceEnabled,
                        onCheckedChange = if (!onlyWhenBluetooth && serviceEnabled) {
                            { onToggleOnlyBluetooth(true) }
                        } else {
                            null
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = BluetoothBlue,
                            checkedBorderColor = BluetoothBlue,
                            uncheckedThumbColor = BluetoothBlue,
                            uncheckedTrackColor = BluetoothBlueContainer,
                            uncheckedBorderColor = BluetoothBlue.copy(alpha = 0.65f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("only_bt_home_switch"),
                    )
                }

                if (btHoldProgress > 0f && onlyWhenBluetooth) {
                    LinearProgressIndicator(
                        progress = { btHoldProgress },
                        color = BluetoothBlue,
                        trackColor = BluetoothBlueContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionsSetupCard(
    enabled: Boolean,
    notificationGranted: Boolean,
    allFilesGranted: Boolean,
    safGranted: Boolean,
    onOpenNotificationAccess: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = "Permisos requeridos",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Permisos necesarios para funcionar",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            PermissionRow(
                enabled = enabled,
                title = "Acceso a notificaciones",
                subtitle = "Para leer mensajes de texto y detectar notas de voz de WhatsApp.",
                granted = notificationGranted,
                buttonLabel = "Activar",
                buttonTag = "grant_notification_access_button",
                onClick = onOpenNotificationAccess,
            )

            PermissionRow(
                enabled = enabled,
                title = "Carpeta de notas de voz (.opus)",
                subtitle = "Para reproducir notas de voz descargadas y limpiar archivos diarios.",
                granted = allFilesGranted || safGranted,
                buttonLabel = "Permitir archivos",
                buttonTag = "grant_files_access_button",
                onClick = onOpenAllFilesAccess,
            )

            if (!allFilesGranted && !safGranted) {
                OutlinedButton(
                    onClick = onPickSafFolder,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pick_saf_folder_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("O elegir carpeta WhatsApp Voice Notes (SAF)")
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    enabled: Boolean,
    title: String,
    subtitle: String,
    granted: Boolean,
    buttonLabel: String,
    buttonTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            if (granted) {
                Text(
                    text = "Listo",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Button(
                    onClick = onClick,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(buttonTag),
                ) {
                    Text(buttonLabel)
                }
            }
        }
    }
}

@Composable
private fun ReadyCompactBanner(
    enabled: Boolean,
    allFilesGranted: Boolean,
    scanCount: Int,
    autoCleanupEnabled: Boolean,
    onNavigateToCleanup: () -> Unit,
) {
    Surface(
        onClick = onNavigateToCleanup,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Permisos activos",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (allFilesGranted) "Todo listo (Texto + Notas .opus)" else "Listo (Texto + Carpeta SAF)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (autoCleanupEnabled) {
                            "Auto-limpieza diaria activa • $scanCount notas en carpeta"
                        } else {
                            "Auto-limpieza pausada • $scanCount notas en carpeta"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.DeleteSweep,
                contentDescription = "Ir a limpieza",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun CallScreeningPermissionBanner(
    enabled: Boolean,
    onActivate: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneInTalk,
                    contentDescription = "Identificador de llamadas",
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Anunciar llamadas normales",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Activa el identificador para decir quién llama apenas repique.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onActivate,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("grant_call_screening_button"),
            ) {
                Text("Activar")
            }
        }
    }
}

@Composable
private fun UsageAccessPermissionBanner(
    enabled: Boolean,
    onActivate: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = "Permiso Acceso de uso",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Falta permiso Acceso de uso",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Text(
                        text = "Actívalo para silenciar y cortar mensajes cuando abras WhatsApp (cualquier chat).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onActivate,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("grant_usage_access_home_button"),
            ) {
                Text("Activar")
            }
        }
    }
}

@Composable
private fun PendingQueueBanner(
    pendingCount: Int,
    countdownSec: Int,
    btConnected: Boolean,
    onFlushNow: () -> Unit,
    onClearPending: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            countdownSec > 0 -> "Leyendo pendientes en ${countdownSec}s…"
                            pendingCount == 1 -> "1 mensaje pendiente sin leer"
                            else -> "$pendingCount mensajes pendientes sin leer"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = when {
                            countdownSec > 0 -> "Audífonos conectados · esperando 15s"
                            btConnected -> "Toca 'Leer ya' para reproducir ahora"
                            else -> "Se leerán 15s después de conectar tus audífonos"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
            if (btConnected) {
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = onFlushNow,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("flush_pending_now_button"),
                ) {
                    Text("Leer ya")
                }
            }
            IconButton(
                onClick = onClearPending,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("clear_pending_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Descartar pendientes",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun QuickActionsRow(
    enabled: Boolean,
    onTestTts: () -> Unit,
    onOpenSimulator: () -> Unit,
    simulationCountdownSec: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FilledTonalButton(
            onClick = onTestTts,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .testTag("test_tts_button"),
            shape = MaterialTheme.shapes.small,
        ) {
            Icon(
                imageVector = Icons.Filled.RecordVoiceOver,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Probar voz")
        }

        OutlinedButton(
            onClick = onOpenSimulator,
            enabled = enabled && simulationCountdownSec == 0,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .testTag("simulate_whatsapp_button"),
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.outlinedButtonColors(),
        ) {
            Icon(
                imageVector = Icons.Filled.Science,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (simulationCountdownSec > 0) "En ${simulationCountdownSec}s…"
                else "Simular mensaje",
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SimulateWhatsAppDialog(
    onDismiss: () -> Unit,
    onRunSimulation: (sender: String, body: String, kind: SimulationKind, delaySeconds: Int) -> Unit,
) {
    var sender by remember { mutableStateOf("Mamá") }
    var body by remember { mutableStateOf("¿Ya saliste? Avísame cuando vayas llegando.") }
    var selectedKind by remember { mutableStateOf(SimulationKind.TEXT) }
    var delayPocket by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Simular entrada",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Prueba mensajes, notas de voz o llamadas entrantes (con regla Bluetooth y lectura por voz).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedKind == SimulationKind.TEXT,
                        onClick = { selectedKind = SimulationKind.TEXT },
                        label = { Text("Texto") },
                    )
                    FilterChip(
                        selected = selectedKind == SimulationKind.VOICE_NOTE,
                        onClick = { selectedKind = SimulationKind.VOICE_NOTE },
                        label = { Text("Nota de voz") },
                    )
                    FilterChip(
                        selected = selectedKind == SimulationKind.PHONE_CALL,
                        onClick = { selectedKind = SimulationKind.PHONE_CALL },
                        label = { Text("Llamada") },
                    )
                    FilterChip(
                        selected = selectedKind == SimulationKind.WHATSAPP_CALL,
                        onClick = { selectedKind = SimulationKind.WHATSAPP_CALL },
                        label = { Text("Llamada WA") },
                    )
                }

                OutlinedTextField(
                    value = sender,
                    onValueChange = { sender = it },
                    label = {
                        Text(
                            if (selectedKind == SimulationKind.PHONE_CALL ||
                                selectedKind == SimulationKind.WHATSAPP_CALL
                            ) {
                                "Nombre o número (ej. 312444556)"
                            } else {
                                "Remitente"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (selectedKind == SimulationKind.TEXT) {
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Mensaje") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(
                        checked = delayPocket,
                        onCheckedChange = { delayPocket = it },
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Esperar 4s (te da tiempo de bloquear el celular)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onRunSimulation(sender, body, selectedKind, if (delayPocket) 4 else 0)
                },
                modifier = Modifier.testTag("confirm_simulate_button"),
            ) {
                Text("Simular ahora")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
private fun EmptyActivityCard() {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Bluetooth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = "Sin mensajes recientes todavía",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Conecta tus audífonos Bluetooth y guarda el teléfono. Aquí verás cada mensaje leído y cada nota de voz reproducida.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EventLogCard(event: AudioEventLog) {
    val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.timestampMs))
    val (badgeText, badgeColor) = when (event.outcome) {
        EventOutcome.READ_TTS -> "Leído por voz" to MaterialTheme.colorScheme.primary
        EventOutcome.PLAYED_VOICE_NOTE -> "Nota .opus reproducida" to MaterialTheme.colorScheme.secondary
        EventOutcome.ANNOUNCED_VOICE_NOTE_ONLY -> "Aviso nota de voz" to MaterialTheme.colorScheme.tertiary
        EventOutcome.SKIPPED_NO_BLUETOOTH -> "Omitido (sin BT)" to MaterialTheme.colorScheme.onSurfaceVariant
        EventOutcome.SKIPPED_DISABLED -> "Pausado" to MaterialTheme.colorScheme.onSurfaceVariant
        EventOutcome.ERROR -> "Error" to MaterialTheme.colorScheme.error
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (event.kind) {
                        MessageKind.VOICE_NOTE -> Icons.Filled.Mic
                        MessageKind.CALL -> Icons.Filled.PhoneInTalk
                        MessageKind.TEST -> Icons.AutoMirrored.Filled.VolumeUp
                        MessageKind.TEXT -> Icons.Outlined.ChatBubbleOutline
                    },
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = event.sender,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = event.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.15f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (event.detail.isNotBlank()) {
                        Text(
                            text = event.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
