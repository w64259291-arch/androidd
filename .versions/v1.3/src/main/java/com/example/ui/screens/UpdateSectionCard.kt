package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.AppUpdateUiState
import java.util.Locale

@Composable
fun UpdateSectionCard(
    savedFeedUrl: String,
    updateState: AppUpdateUiState,
    onCheckForUpdates: (String) -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var urlInput by rememberSaveable { mutableStateOf(savedFeedUrl) }
    var showFormatHelp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(savedFeedUrl) {
        if (urlInput.isBlank() && savedFeedUrl.isNotBlank()) {
            urlInput = savedFeedUrl
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Actualizaciones de la app",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = "Actualiza OídoBT por internet sin usar cable USB. Solo ingresa tu repositorio de GitHub (usuario/repo) o el enlace HTTPS a version.json.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
                enabled = updateState !is AppUpdateUiState.Downloading,
                label = { Text("Enlace de actualización o usuario/repo") },
                placeholder = { Text("ej: nacho/oidobt o https://.../version.json") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_feed_url_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { onCheckForUpdates(urlInput) },
                    enabled = updateState !is AppUpdateUiState.Checking &&
                        updateState !is AppUpdateUiState.Downloading,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("check_update_button"),
                ) {
                    if (updateState is AppUpdateUiState.Checking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buscando...")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buscar actualización")
                    }
                }
            }

            when (updateState) {
                AppUpdateUiState.Idle,
                AppUpdateUiState.Checking,
                -> Unit

                is AppUpdateUiState.UpToDate -> {
                    UpdateStatusBanner(
                        icon = Icons.Filled.CheckCircle,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        text = "Ya tienes la última versión (v${updateState.currentVersionName}).",
                        onDismiss = onDismissMessage,
                    )
                }

                is AppUpdateUiState.UpdateAvailable -> {
                    val info = updateState.update
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Nueva versión disponible: v${info.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            if (info.releaseNotes.isNotBlank()) {
                                Text(
                                    text = info.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Button(
                                onClick = onDownloadUpdate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("download_update_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Descargar v${info.versionName}")
                            }
                        }
                    }
                }

                is AppUpdateUiState.Downloading -> {
                    val downloadedLabel = formatBytesCompact(updateState.downloadedBytes)
                    val totalLabel = if (updateState.totalBytes > 0L) {
                        " / ${formatBytesCompact(updateState.totalBytes)}"
                    } else {
                        ""
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (updateState.progressPercent >= 0) {
                                    "Descargando v${updateState.versionName}... ${updateState.progressPercent}% ($downloadedLabel$totalLabel)"
                                } else {
                                    "Descargando v${updateState.versionName}... ($downloadedLabel)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (updateState.progressPercent >= 0) {
                                LinearProgressIndicator(
                                    progress = { updateState.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            OutlinedButton(
                                onClick = onCancelDownload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("cancel_update_download_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Cancelar descarga")
                            }
                        }
                    }
                }

                is AppUpdateUiState.ReadyToInstall -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (updateState.needsInstallPermission) {
                                    "v${updateState.versionName} lista. Primero autoriza a OídoBT para instalar actualizaciones."
                                } else {
                                    "v${updateState.versionName} descargada y verificada. Toca para instalar encima sin perder tus ajustes."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            if (updateState.needsInstallPermission) {
                                Button(
                                    onClick = onOpenUnknownSourcesSettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("allow_install_packages_button"),
                                ) {
                                    Text("Permitir instalar actualizaciones")
                                }
                            } else {
                                Button(
                                    onClick = onInstallUpdate,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("install_update_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.InstallMobile,
                                        contentDescription = null,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Instalar v${updateState.versionName}")
                                }
                            }
                        }
                    }
                }

                is AppUpdateUiState.Error -> {
                    UpdateStatusBanner(
                        icon = Icons.Filled.ErrorOutline,
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        text = updateState.message,
                        onDismiss = onDismissMessage,
                    )
                }
            }

            TextButton(
                onClick = { showFormatHelp = !showFormatHelp },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("update_format_help_button"),
            ) {
                Icon(
                    imageVector = if (showFormatHelp) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showFormatHelp) "Ocultar ayuda de formato" else "Ver cómo subir la versión nueva")
            }

            AnimatedVisibility(visible = showFormatHelp) {
                val exampleJson = remember {
                    """
                    {
                      "versionCode": 5,
                      "versionName": "1.4",
                      "apkUrl": "https://tu-enlace/OidoBT-v1.4.apk",
                      "notes": "Cambios de la versión"
                    }
                    """.trimIndent()
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Opción A (GitHub Releases): crea un release con tag v1.4, adjunta el APK y escribe usuario/repositorio arriba.\n\nOpción B (JSON directo): aloja un archivo version.json por HTTPS con esta estructura:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = exampleJson,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    text: String,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text("OK", color = contentColor)
            }
        }
    }
}

private fun formatBytesCompact(bytes: Long): String {
    return if (bytes >= 1024L * 1024L) {
        String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    } else {
        "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}
