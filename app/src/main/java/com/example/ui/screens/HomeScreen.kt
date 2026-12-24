package com.example.ui.screens

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.TrialCounter
import com.example.reader.DocumentReaderState
import com.example.ui.MainUiState
import com.example.ui.SimulationKind
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.OrangeButtonBg
import com.example.ui.theme.OrangeButtonContent
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalLayoutApi::class)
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
    onVisibleEnabledChange: (Boolean) -> Unit,
    onVisibleTypeChange: (String) -> Unit,
    onVisibleWhatsAppChange: (String) -> Unit,
    onVisibleTelegramTokenChange: (String) -> Unit,
    onVisibleTelegramChatIdChange: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    hasApiKey: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isReady = state.permissions.notificationListenerGranted &&
        state.permissions.hasAnyVoiceNoteStorageAccess
    val isServiceEnabled = state.settings.serviceEnabled
    var trialCount by remember { mutableStateOf(TrialCounter.getCount(context)) }

    LaunchedEffect(state.settings.visibleForwardEnabled) {
        trialCount = TrialCounter.getCount(context)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                BluetoothToggleCard(
                    serviceEnabled = isServiceEnabled,
                    onToggleService = onToggleService,
                )
            }

            item {
                WhatabotCard(
                    enabled = isServiceEnabled,
                    forwardEnabled = state.settings.visibleForwardEnabled,
                    forwardType = state.settings.visibleForwardType,
                    whatsAppPhone = state.settings.visibleWhatsAppPhone,
                    telegramToken = state.settings.visibleTelegramToken,
                    telegramChatId = state.settings.visibleTelegramChatId,
                    trialCount = trialCount,
                    hasApiKey = hasApiKey,
                    onSaveApiKey = onSaveApiKey,
                    onEnabledChange = onVisibleEnabledChange,
                    onTypeChange = onVisibleTypeChange,
                    onWhatsAppChange = onVisibleWhatsAppChange,
                    onTelegramTokenChange = onVisibleTelegramTokenChange,
                    onTelegramChatIdChange = onVisibleTelegramChatIdChange,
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
                    modifier = Modifier.fillMaxWidth().height(56.dp).testTag("open_documents_button"),
                ) {
                    Icon(Icons.Filled.MenuBook, null, Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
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
        }
    }
}

@Composable
private fun BluetoothToggleCard(
    serviceEnabled: Boolean,
    onToggleService: (Boolean) -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth().pointerInput(serviceEnabled) {
            detectTapGestures(
                onPress = {
                    val completed = withTimeoutOrNull(3000L) { tryAwaitRelease() }
                    if (completed == null) onToggleService(!serviceEnabled)
                },
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Headphones, null, tint = BluetoothBlue, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                text = if (serviceEnabled) "Bluetooth" else "Bluetoot",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatabotCard(
    enabled: Boolean,
    forwardEnabled: Boolean,
    forwardType: String,
    whatsAppPhone: String,
    telegramToken: String,
    telegramChatId: String,
    trialCount: Int,
    hasApiKey: () -> Boolean,
    onSaveApiKey: (String) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onTypeChange: (String) -> Unit,
    onWhatsAppChange: (String) -> Unit,
    onTelegramTokenChange: (String) -> Unit,
    onTelegramChatIdChange: (String) -> Unit,
) {
    var phoneField by remember(whatsAppPhone) { mutableStateOf(whatsAppPhone) }
    var tgTokenField by remember(telegramToken) { mutableStateOf(telegramToken) }
    var tgChatField by remember(telegramChatId) { mutableStateOf(telegramChatId) }
    var apiKeyField by remember { mutableStateOf("") }
    var savedNotice by remember { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Whatabot", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "$trialCount / ${TrialCounter.MAX_MESSAGES}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Reenviar notificaciones aquí", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = forwardEnabled, enabled = enabled, onCheckedChange = onEnabledChange)
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = forwardType.uppercase() == "WHATSAPP",
                    enabled = enabled && forwardEnabled,
                    onClick = { onTypeChange("WHATSAPP") },
                    label = { Text("WhatsApp") },
                )
                FilterChip(
                    selected = forwardType.uppercase() == "TELEGRAM",
                    enabled = enabled && forwardEnabled,
                    onClick = { onTypeChange("TELEGRAM") },
                    label = { Text("Telegram") },
                )
            }

            if (forwardType.uppercase() == "TELEGRAM") {
                OutlinedTextField(
                    value = tgTokenField,
                    onValueChange = { tgTokenField = it; onTelegramTokenChange(it) },
                    label = { Text("Token del bot (@BotFather)") },
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tgChatField,
                    onValueChange = { tgChatField = it; onTelegramChatIdChange(it) },
                    label = { Text("Chat ID (numérico)") },
                    singleLine = true,
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = phoneField,
                    onValueChange = { phoneField = it; onWhatsAppChange(it) },
                    label = { Text("Número WhatsApp destino (con indicativo 57...)") },
                    singleLine = true,
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKeyField,
                    onValueChange = { apiKeyField = it },
                    label = { Text("ApiKey de Whatabot") },
                    singleLine = true,
                    enabled = enabled,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    onClick = {
                        onSaveApiKey(apiKeyField.trim())
                        apiKeyField = ""
                        savedNotice = true
                    },
                    enabled = enabled && apiKeyField.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text("Guardar ApiKey")
                }
                Text(
                    text = when {
                        savedNotice -> "ApiKey guardada en este dispositivo."
                        hasApiKey() -> "Ya hay una ApiKey guardada en este dispositivo."
                        else -> "Todavía no hay ApiKey de Whatabot guardada."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WarningAmber, null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text("Permisos necesarios para funcionar", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            PermissionRow(enabled, "Acceso a notificaciones", "Para detectar mensajes, notas y fotos.", notificationGranted, "Activar", onOpenNotificationAccess)
            PermissionRow(enabled, "Carpeta de notas de voz (.opus)", "Para transcribir notas de voz.", allFilesGranted || safGranted, "Permitir archivos", onOpenAllFilesAccess)
            if (!allFilesGranted && !safGranted) {
                OutlinedButton(
                    onClick = onPickSafFolder,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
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
    onClick: () -> Unit,
) {
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(title, style = MaterialTheme.typography.labelLarge)
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            if (granted) {
                Text("Listo", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            } else {
                Button(onClick = onClick, enabled = enabled) { Text(buttonLabel) }
            }
        }
    }
}
