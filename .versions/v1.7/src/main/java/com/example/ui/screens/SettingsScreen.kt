package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.AppUpdateUiState
import com.example.ui.MainUiState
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
    modifier: Modifier = Modifier,
) {
    val waitOptions = listOf(6, 10, 12, 20)
    val isServiceEnabled = state.settings.serviceEnabled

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
            if (!isServiceEnabled) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Interruptor principal apagado · Enciéndelo en Inicio para editar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isServiceEnabled) 1f else 0.42f),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Comportamiento con audífonos",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        SettingToggleRow(
                            title = "Solo con audífonos Bluetooth",
                            subtitle = "Activa la lectura únicamente cuando detecta audífonos o audio Bluetooth.",
                            checked = state.settings.onlyWhenBluetoothConnected,
                            enabled = isServiceEnabled,
                            testTag = "only_bluetooth_switch",
                            onCheckedChange = onToggleOnlyBluetooth,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Leer pendientes al conectar BT (15s)",
                            subtitle = "Espera 15s al conectar audífonos para leer mensajes aún sin abrir; los mensajes nuevos siguen su tiempo normal.",
                            checked = state.settings.readPendingOnBluetoothConnect,
                            enabled = isServiceEnabled,
                            testTag = "read_pending_bt_switch",
                            onCheckedChange = onToggleReadPendingBt,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Anunciar llamadas entrantes",
                            subtitle = "Dice quién llama (nombre o número) en llamadas normales y de WhatsApp cuando usas audífonos.",
                            checked = state.settings.announceIncomingCalls,
                            enabled = isServiceEnabled,
                            testTag = "announce_calls_switch",
                            onCheckedChange = onToggleAnnounceCalls,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Leer mensajes de texto (TTS)",
                            subtitle = "Pasa automáticamente los mensajes escritos de WhatsApp a voz.",
                            checked = state.settings.readTextMessages,
                            enabled = isServiceEnabled,
                            testTag = "read_text_switch",
                            onCheckedChange = onToggleReadText,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Reproducir notas de voz (.opus)",
                            subtitle = "Vigila la carpeta de WhatsApp Voice Notes y reproduce el audio al llegar.",
                            checked = state.settings.playVoiceNotes,
                            enabled = isServiceEnabled,
                            testTag = "play_voice_notes_switch",
                            onCheckedChange = onTogglePlayVoiceNotes,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Avisar si el audio no descarga",
                            subtitle = "Si el .opus no llega a tiempo, te avisa por voz quién mandó la nota.",
                            checked = state.settings.announceVoiceNoteFallback,
                            enabled = isServiceEnabled,
                            testTag = "voice_fallback_switch",
                            onCheckedChange = onToggleVoiceFallback,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Anunciar nombre del remitente",
                            subtitle = "Dice quién envía el mensaje antes de leerlo o reproducirlo.",
                            checked = state.settings.announceSenderName,
                            enabled = isServiceEnabled,
                            testTag = "announce_sender_switch",
                            onCheckedChange = onToggleAnnounceSender,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingToggleRow(
                            title = "Cortar lectura al abrir WhatsApp",
                            subtitle = "Detiene el mensaje o nota de voz que está sonando si abres WhatsApp (cualquier chat).",
                            checked = state.settings.stopReadingWhenWhatsAppOpens,
                            enabled = isServiceEnabled,
                            testTag = "stop_on_whatsapp_open_switch",
                            onCheckedChange = onToggleStopOnWhatsAppOpen,
                        )

                        if (state.settings.stopReadingWhenWhatsAppOpens && !state.permissions.usageAccessGranted) {
                            FilledTonalButton(
                                onClick = onOpenUsageAccessSettings,
                                enabled = isServiceEnabled,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("usage_access_settings_button"),
                            ) {
                                Text("Activar permiso Acceso de uso (para detectar WhatsApp)")
                            }
                        } else if (state.settings.stopReadingWhenWhatsAppOpens) {
                            Text(
                                text = "Permiso Acceso de uso activo",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isServiceEnabled) 1f else 0.42f),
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
                            Text(
                                text = "Velocidad de voz",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = String.format(Locale.getDefault(), "%.2fx", state.settings.speechRate),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Slider(
                            value = state.settings.speechRate,
                            onValueChange = onSpeechRateChange,
                            enabled = isServiceEnabled,
                            valueRange = 0.7f..1.6f,
                            modifier = Modifier.testTag("speech_rate_slider"),
                        )

                        FilledTonalButton(
                            onClick = onTestTts,
                            enabled = isServiceEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RecordVoiceOver,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Escuchar prueba con esta velocidad")
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Text(
                            text = "Tiempo de espera para descarga .opus",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Cuántos segundos esperar a que WhatsApp descargue la nota de voz antes de pasar al aviso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            waitOptions.forEach { seconds ->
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

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isServiceEnabled) 1f else 0.42f),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Configuración recomendada en WhatsApp",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = "1. En WhatsApp > Ajustes > Almacenamiento y datos: activa Descarga automática de Audio con datos móviles y Wi-Fi.\n" +
                                "2. En WhatsApp > Ajustes > Notificaciones: mantén activada la vista previa del mensaje.\n" +
                                "3. En Ajustes de Android > Batería: permite que WhatsApp y OídoBT funcionen sin restricciones en segundo plano.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = onOpenBatterySettings,
                            enabled = isServiceEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("battery_optimization_settings_button"),
                        ) {
                            Text(
                                if (state.permissions.ignoringBatteryOptimizations) {
                                    "Batería sin restricciones (Activo)"
                                } else {
                                    "Quitar restricción de batería (recomendado)"
                                },
                            )
                        }
                    }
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
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
