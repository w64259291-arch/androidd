package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PlaybackStatus
import com.example.data.RecentVoiceNoteItem
import com.example.ui.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleanupScreen(
    state: MainUiState,
    onToggleAutoCleanup: (Boolean) -> Unit,
    onSelectRetentionHours: (Int) -> Unit,
    onRunCleanupNow: () -> Unit,
    onRescanStorage: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onPlayVoiceNote: (RecentVoiceNoteItem) -> Unit,
    onStopPlayback: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retentionOptions = listOf(
        6 to "6 horas",
        12 to "12 horas",
        24 to "24h (Cada día)",
        48 to "48 horas",
        168 to "7 días",
    )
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
                CleanupHeroCard(
                    state = state,
                    enabled = isServiceEnabled,
                    onRunCleanupNow = onRunCleanupNow,
                    onRescanStorage = onRescanStorage,
                )
            }

            if (state.lastManualCleanupMessage != null) {
                item {
                    Surface(
                        onClick = onDismissBanner,
                        enabled = isServiceEnabled,
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (isServiceEnabled) 1f else 0.42f),
                    ) {
                        Text(
                            text = state.lastManualCleanupMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp),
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
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-limpieza diaria",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Elimina notas de voz .opus antiguas automáticamente cada 24 horas para no llenar tu memoria.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = state.settings.autoCleanupEnabled,
                                enabled = isServiceEnabled,
                                onCheckedChange = onToggleAutoCleanup,
                                modifier = Modifier.testTag("auto_cleanup_switch"),
                            )
                        }

                        Text(
                            text = "Borrar audios más antiguos que:",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            retentionOptions.forEach { (hours, label) ->
                                FilterChip(
                                    selected = state.settings.cleanupRetentionHours == hours,
                                    enabled = isServiceEnabled,
                                    onClick = { onSelectRetentionHours(hours) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("retention_${hours}h_chip"),
                                )
                            }
                        }
                    }
                }
            }

            item {
                FolderStatusCard(
                    state = state,
                    enabled = isServiceEnabled,
                    onOpenAllFilesAccess = onOpenAllFilesAccess,
                    onPickSafFolder = onPickSafFolder,
                )
            }

            if (state.recentVoiceNotes.isNotEmpty()) {
                item {
                    RecentVoiceNotesCard(
                        notes = state.recentVoiceNotes,
                        playbackStatus = state.playbackStatus,
                        enabled = isServiceEnabled,
                        onPlayVoiceNote = onPlayVoiceNote,
                        onStopPlayback = onStopPlayback,
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanupHeroCard(
    state: MainUiState,
    enabled: Boolean,
    onRunCleanupNow: () -> Unit,
    onRescanStorage: () -> Unit,
) {
    val countdownText = formatCountdownText(
        autoEnabled = state.settings.autoCleanupEnabled,
        lastCleanupMs = state.settings.lastCleanupTimestampMs,
        nowMs = state.nowMs,
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surface,
                        ),
                    ),
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = "Temporizador diario",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Temporizador diario .opus",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = countdownText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                IconButton(
                    onClick = onRescanStorage,
                    enabled = enabled && !state.isScanning,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    if (state.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Reescanear carpeta",
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatPill(
                    label = "Notas actuales",
                    value = "${state.scanStats.totalFiles}",
                    subvalue = formatSize(state.scanStats.totalBytes),
                    modifier = Modifier.weight(1f),
                )
                StatPill(
                    label = "Listas para borrar",
                    value = "${state.scanStats.eligibleForDeletionCount}",
                    subvalue = formatSize(state.scanStats.eligibleBytes),
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = onRunCleanupNow,
                enabled = enabled && !state.isCleaning && state.permissions.hasAnyVoiceNoteStorageAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("run_cleanup_now_button"),
                shape = MaterialTheme.shapes.small,
            ) {
                if (state.isCleaning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Limpiando archivos…")
                } else {
                    Icon(
                        imageVector = Icons.Filled.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Limpiar notas antiguas ahora")
                }
            }
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    subvalue: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subvalue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun FolderStatusCard(
    state: MainUiState,
    enabled: Boolean,
    onOpenAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.SdStorage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Carpetas vigiladas y ahorro",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (!state.permissions.hasAnyVoiceNoteStorageAccess) {
                Text(
                    text = "Concede acceso a archivos o elige la carpeta de WhatsApp Voice Notes para escanear y liberar memoria automáticamente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onOpenAllFilesAccess,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Text("Permitir archivos")
                    }
                    OutlinedButton(
                        onClick = onPickSafFolder,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Elegir SAF")
                    }
                }
            } else {
                val pathsText = if (state.scanStats.scannedPaths.isEmpty()) {
                    "No se encontraron carpetas de WhatsApp Voice Notes todavía (se crean al recibir tu primera nota)."
                } else {
                    state.scanStats.scannedPaths.joinToString("\n")
                }
                Text(
                    text = pathsText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )

                val lastTs = state.settings.lastCleanupTimestampMs
                val lastRunLabel = if (lastTs > 0L) {
                    val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(lastTs))
                    "Última limpieza: $fmt (${state.settings.lastCleanupDeletedCount} borradas)"
                } else {
                    "Aún no se ha ejecutado ninguna limpieza."
                }
                Text(
                    text = lastRunLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Total liberado desde instalación: ${formatSize(state.settings.totalFreedBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RecentVoiceNotesCard(
    notes: List<RecentVoiceNoteItem>,
    playbackStatus: PlaybackStatus,
    enabled: Boolean,
    onPlayVoiceNote: (RecentVoiceNoteItem) -> Unit,
    onStopPlayback: () -> Unit,
) {
    val activeFileName = (playbackStatus as? PlaybackStatus.PlayingVoiceNote)?.fileName
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Notas recientes en carpeta (${notes.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Audios .opus guardados por WhatsApp (más recientes primero)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            notes.forEachIndexed { index, note ->
                val isPlayingThis = activeFileName == note.displayName
                val timeLabel = SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault())
                    .format(Date(note.lastModifiedMs))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isPlayingThis) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = timeLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${note.displayName} • ${formatSize(note.sizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                if (isPlayingThis) onStopPlayback() else onPlayVoiceNote(note)
                            },
                            enabled = enabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("play_folder_opus_$index"),
                        ) {
                            Icon(
                                imageVector = if (isPlayingThis) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlayingThis) "Detener nota" else "Reproducir nota",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCountdownText(autoEnabled: Boolean, lastCleanupMs: Long, nowMs: Long): String {
    if (!autoEnabled) return "Auto-limpieza desactivada"
    if (lastCleanupMs <= 0L) return "Programada cada 24 horas"
    val nextMs = lastCleanupMs + 24L * 3_600_000L
    val diff = nextMs - nowMs
    if (diff <= 0L) return "Limpieza programada muy pronto"
    val hours = diff / 3_600_000L
    val mins = (diff % 3_600_000L) / 60_000L
    return "Próxima limpieza en ${hours}h ${mins}m"
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) String.format(Locale.getDefault(), "%.1f MB", mb) else "${bytes / 1024} KB"
}
