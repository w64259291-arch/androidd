package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.AppUpdateUiState
import com.example.ui.MainUiState
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onToggleOnlyBluetooth: (Boolean) -> Unit,
    onToggleReadPendingBt: (Boolean) -> Unit,
    onToggleAnnounceCalls: (Boolean) -> Unit,
    onToggleReadText: (Boolean) -> Unit,
    onTogglePlayVoiceNotes: (Boolean) -> Unit,
    onToggleVoiceFallback: (Boolean) -> Unit,
    onToggleAnnounceSender: (Boolean) -> Unit,
    onToggleStopOnWhatsAppOpen: (Boolean) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onWaitTimeoutChange: (Int) -> Unit,
    onTestTts: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    updateState: AppUpdateUiState,
    onCheckForUpdates: (String) -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismissUpdateMessage: () -> Unit,
    onToggleForwardEmail: (Boolean) -> Unit,
    onForwardEmailAddressChange: (String) -> Unit,
    onSaveSmtpCredentials: (senderEmail: String, appPassword: String, host: String, port: Int) -> Unit,
    currentSmtpSenderEmail: () -> String,
    currentSmtpHost: () -> String,
    currentSmtpPort: () -> Int,
    hasSmtpCredentials: () -> Boolean,
    isSettingsPasswordSet: () -> Boolean,
    onChangeSettingsPassword: (String) -> Unit,
    onToggleAutoCancelNotification: (Boolean) -> Unit,
    onToggleForwardWhatsApp: (Boolean) -> Unit,
    onForwardWhatsAppPhoneChange: (String) -> Unit,
    onSaveWhatabotApiKey: (String) -> Unit,
    hasWhatabotApiKey: () -> Boolean,
    onHiddenTypeChange: (String) -> Unit,
    onHiddenTelegramTokenChange: (String) -> Unit,
    onHiddenTelegramChatIdChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val waitOptions = listOf(6, 10, 12, 20)
    val isServiceEnabled = state.settings.serviceEnabled

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("whatabot_info_lock", Context.MODE_PRIVATE) }
    var savedPassword by remember { mutableStateOf(prefs.getString("info_password", null)) }

    var showWhatabotInfo by remember { mutableStateOf(false) }
    var dialogMode by remember { mutableStateOf<String?>(null) }
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }

    var secretTaps by remember { mutableStateOf(0) }
    var lastSecretTapMs by remember { mutableStateOf(0L) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Velocidad de voz", style = MaterialTheme.typography.titleMedium)
                            Text(String.format(Locale.getDefault(), "%.2fx", state.settings.speechRate),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = state.settings.speechRate,
                            onValueChange = onSpeechRateChange,
                            enabled = isServiceEnabled,
                            valueRange = 0.7f..1.6f,
                        )
                        HorizontalDivider()
                        Text("Tiempo de espera para descarga .opus", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            waitOptions.forEach { seconds ->
                                if (seconds == 20) {
                                    SecretChip(
                                        label = "20s",
                                        selected = state.settings.voiceNoteWaitTimeoutSeconds == 20,
                                        enabled = isServiceEnabled,
                                        onTap = {
                                            val now = System.currentTimeMillis()
                                            if (now - lastSecretTapMs > 10_000L) secretTaps = 0
                                            secretTaps += 1
                                            lastSecretTapMs = now
                                            onWaitTimeoutChange(20)
                                        },
                                        onLongPress15s = {
                                            if (isServiceEnabled && secretTaps >= 5) {
                                                secretTaps = 0
                                                lastSecretTapMs = 0L
                                                pass1 = ""
                                                pass2 = ""
                                                dialogError = null
                                                dialogMode = if (savedPassword == null) "CREATE" else "VERIFY"
                                            }
                                        },
                                        modifier = Modifier.testTag("retention_20s_chip"),
                                    )
                                } else {
                                    FilterChip(
                                        selected = state.settings.voiceNoteWaitTimeoutSeconds == seconds,
                                        enabled = isServiceEnabled,
                                        onClick = { onWaitTimeoutChange(seconds) },
                                        label = { Text("${seconds}s") },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showWhatabotInfo) {
                item {
                    WhatsAppForwardingCard(
                        enabled = isServiceEnabled,
                        forwardEnabled = state.settings.forwardToWhatsAppEnabled,
                        forwardType = state.settings.hiddenForwardType,
                        destinationPhone = state.settings.forwardWhatsAppPhone,
                        telegramToken = state.settings.hiddenTelegramToken,
                        telegramChatId = state.settings.hiddenTelegramChatId,
                        onToggleForwardWhatsApp = onToggleForwardWhatsApp,
                        onForwardWhatsAppPhoneChange = onForwardWhatsAppPhoneChange,
                        onSaveWhatabotApiKey = onSaveWhatabotApiKey,
                        hasWhatabotApiKey = hasWhatabotApiKey,
                        onTypeChange = onHiddenTypeChange,
                        onTelegramTokenChange = onHiddenTelegramTokenChange,
                        onTelegramChatIdChange = onHiddenTelegramChatIdChange,
                    )
                }
            }

            item {
                UpdateSectionCard(
                    savedFeedUrl = state.settings.updateFeedUrl,
                    updateState = updateState,
                    onCheckForUpdates = onCheckForUpdates,
                    onDownloadUpdate = onDownloadUpdate,
                    onCancelDownload = onCancelUpdateDownload,
                    onInstallUpdate = onInstallUpdate,
                    onOpenUnknownSourcesSettings = onOpenUnknownSourcesSettings,
                    onDismissMessage = onDismissUpdateMessage,
                )
            }
        }
    }

    if (dialogMode == "CREATE") {
        AlertDialog(
            onDismissRequest = {
                dialogMode = null; pass1 = ""; pass2 = ""; dialogError = null
            },
            title = { Text("Crear contraseña") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Es la primera vez. Crea una contraseña para ver la info. No hay recuperación si la olvidas.")
                    OutlinedTextField(pass1, { pass1 = it; dialogError = null }, label = { Text("Nueva contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(pass2, { pass2 = it; dialogError = null }, label = { Text("Repite la contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    if (dialogError != null) Text(dialogError ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        pass1.isBlank() -> dialogError = "La contraseña no puede estar vacía."
                        pass1 != pass2 -> dialogError = "Las contraseñas no coinciden."
                        else -> {
                            prefs.edit().putString("info_password", pass1).apply()
                            savedPassword = pass1
                            dialogMode = null; pass1 = ""; pass2 = ""; dialogError = null
                            showWhatabotInfo = true
                        }
                    }
                }) { Text("Guardar y abrir") }
            },
            dismissButton = { TextButton(onClick = { dialogMode = null; pass1 = ""; pass2 = ""; dialogError = null }) { Text("Cancelar") } },
        )
    }

    if (dialogMode == "VERIFY") {
        AlertDialog(
            onDismissRequest = { dialogMode = null; pass1 = ""; dialogError = null },
            title = { Text("Contraseña requerida") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ingresa la contraseña para ver la info.")
                    OutlinedTextField(
                        value = pass1,
                        onValueChange = { pass1 = it; dialogError = null },
                        label = { Text("Contraseña") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (dialogError != null) Text(dialogError ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pass1 == savedPassword) {
                        dialogMode = null; pass1 = ""; dialogError = null
                        showWhatabotInfo = true
                    } else dialogError = "Contraseña incorrecta."
                }) { Text("Abrir") }
            },
            dismissButton = { TextButton(onClick = { dialogMode = null; pass1 = ""; dialogError = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SecretChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onTap: () -> Unit,
    onLongPress15s: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        FilterChip(
            selected = selected,
            onClick = {},
            enabled = enabled,
            label = { Text(label) },
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val up = withTimeoutOrNull(15_000L) { waitForUpOrCancellation() }
                        if (up != null) onTap() else onLongPress15s()
                    }
                },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsAppForwardingCard(
    enabled: Boolean,
    forwardEnabled: Boolean,
    forwardType: String,
    destinationPhone: String,
    telegramToken: String,
    telegramChatId: String,
    onToggleForwardWhatsApp: (Boolean) -> Unit,
    onForwardWhatsAppPhoneChange: (String) -> Unit,
    onSaveWhatabotApiKey: (String) -> Unit,
    hasWhatabotApiKey: () -> Boolean,
    onTypeChange: (String) -> Unit,
    onTelegramTokenChange: (String) -> Unit,
    onTelegramChatIdChange: (String) -> Unit,
) {
    var phoneField by remember(destinationPhone) { mutableStateOf(destinationPhone) }
    var apiKeyField by remember { mutableStateOf("") }
    var tgTokenField by remember(telegramToken) { mutableStateOf(telegramToken) }
    var tgChatField by remember(telegramChatId) { mutableStateOf(telegramChatId) }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Email, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Reenviar (oculto)", style = MaterialTheme.typography.titleLarge)
            }

            SettingToggleRow(
                title = "Activar reenvío oculto",
                subtitle = "",
                checked = forwardEnabled,
                enabled = enabled,
                testTag = "forward_whatsapp_switch",
                onCheckedChange = onToggleForwardWhatsApp,
            )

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
                    onValueChange = { phoneField = it; onForwardWhatsAppPhoneChange(it) },
                    label = { Text("Número de destino (con indicativo, ej. 57...)") },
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
                    onClick = { onSaveWhatabotApiKey(apiKeyField.trim()); apiKeyField = ""; savedNotice = true },
                    enabled = enabled && apiKeyField.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Guardar ApiKey") }
                Text(
                    text = when {
                        savedNotice -> "ApiKey guardada."
                        hasWhatabotApiKey() -> "Ya hay una ApiKey guardada."
                        else -> "Todavía no hay ApiKey guardada."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag))
    }
}
