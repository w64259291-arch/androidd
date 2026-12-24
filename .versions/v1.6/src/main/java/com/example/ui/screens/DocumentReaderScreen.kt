package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.reader.DocumentReaderState
import com.example.ui.theme.ModestCyanBg
import com.example.ui.theme.ModestCyanContent
import com.example.ui.theme.OrangeButtonBg
import com.example.ui.theme.OrangeButtonContent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentReaderScreen(
    readerState: DocumentReaderState,
    serviceEnabled: Boolean,
    isWhatsAppMuted: Boolean,
    onToggleMuteWhatsApp: (Boolean) -> Unit,
    onBack: () -> Unit,
    onPickDocument: () -> Unit,
    onTextChanged: (String) -> Unit,
    onPasteText: (String) -> Unit,
    onClearDocument: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onJumpToChunk: (Int) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val speedOptions = listOf(0.85f to "0.85x", 1.0f to "1.0x", 1.2f to "1.2x", 1.4f to "1.4x")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = OrangeButtonBg,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Leer documentos",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("doc_reader_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!serviceEnabled) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Interruptor principal apagado · Enciéndelo en Inicio para editar o reproducir",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                item {
                    ReaderPlayerCard(
                        readerState = readerState,
                        enabled = serviceEnabled,
                        speedOptions = speedOptions,
                        onTogglePlayPause = onTogglePlayPause,
                        onStop = onStop,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onSpeechRateChange = onSpeechRateChange,
                    )
                }

                item {
                    if (isWhatsAppMuted) {
                        Button(
                            onClick = { onToggleMuteWhatsApp(false) },
                            enabled = serviceEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("doc_mute_whatsapp_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("NO RECIBIR NOT WHATSAPP")
                        }
                    } else {
                        Button(
                            onClick = { onToggleMuteWhatsApp(true) },
                            enabled = serviceEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ModestCyanBg,
                                contentColor = ModestCyanContent,
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("doc_mute_whatsapp_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("SÍ SE RECIBIRÁN NOTIFICACIONES")
                        }
                    }
                }

                if (readerState.errorMessage != null) {
                    item {
                        Surface(
                            onClick = onDismissError,
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = readerState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onPickDocument,
                            enabled = serviceEnabled && !readerState.isLoadingFile,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OrangeButtonBg,
                                contentColor = OrangeButtonContent,
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(50.dp)
                                .testTag("load_document_file_button"),
                        ) {
                            if (readerState.isLoadingFile) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = OrangeButtonContent,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Cargar PDF / Word",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                val clipText = clipboard.getText()?.text
                                if (!clipText.isNullOrBlank()) {
                                    onPasteText(clipText)
                                }
                            },
                            enabled = serviceEnabled,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(50.dp)
                                .testTag("paste_document_text_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pegar")
                        }
                    }
                }

                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (serviceEnabled) 1f else 0.42f),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = readerState.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (readerState.rawText.isNotBlank()) {
                                    TextButton(
                                        onClick = onClearDocument,
                                        enabled = serviceEnabled,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Limpiar texto",
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Limpiar")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = readerState.rawText,
                                onValueChange = onTextChanged,
                                enabled = serviceEnabled,
                                readOnly = !serviceEnabled,
                                label = { Text("Pega aquí tus apuntes o carga un archivo (.pdf, .docx, .txt)") },
                                minLines = 5,
                                maxLines = 10,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("document_text_input"),
                            )
                        }
                    }
                }

                if (readerState.chunks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Fragmentos de estudio (${readerState.chunks.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.alpha(if (serviceEnabled) 1f else 0.42f),
                        )
                    }

                    itemsIndexed(readerState.chunks) { index, chunk ->
                        val isActive = index == readerState.currentChunkIndex &&
                            (readerState.isPlaying || readerState.isPaused)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isActive) {
                                OrangeButtonBg.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (serviceEnabled) 1f else 0.42f)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(enabled = serviceEnabled) { onJumpToChunk(index) },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "${index + 1}.",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isActive) OrangeButtonBg else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = chunk,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderPlayerCard(
    readerState: DocumentReaderState,
    enabled: Boolean,
    speedOptions: List<Pair<Float, String>>,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
) {
    val total = readerState.chunks.size
    val progress = if (total > 0) {
        ((readerState.currentChunkIndex + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            readerState.isPlaying -> "Reproduciendo estudio"
                            readerState.isPaused -> "En pausa"
                            readerState.hasContent -> "Listo para reproducir"
                            else -> "Sin documento cargado"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = if (readerState.isPlaying) OrangeButtonBg else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (total > 0) {
                            "Fragmento ${readerState.currentChunkIndex + 1} de $total"
                        } else {
                            "Carga un PDF, Word o pega tu texto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = OrangeButtonBg.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = null,
                            tint = OrangeButtonBg,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Botón BT activo",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrangeButtonBg,
                        )
                    }
                }
            }

            if (total > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = OrangeButtonBg,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onSkipPrevious,
                    enabled = enabled && total > 0,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Fragmento anterior",
                        modifier = Modifier.size(30.dp),
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    enabled = enabled && (readerState.hasContent || readerState.rawText.isNotBlank()),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = OrangeButtonBg,
                        contentColor = OrangeButtonContent,
                    ),
                    modifier = Modifier
                        .size(62.dp)
                        .testTag("doc_play_pause_button"),
                ) {
                    Icon(
                        imageVector = if (readerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (readerState.isPlaying) "Pausar lectura" else "Reproducir lectura",
                        modifier = Modifier.size(34.dp),
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                IconButton(
                    onClick = onSkipNext,
                    enabled = enabled && total > 0,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Siguiente fragmento",
                        modifier = Modifier.size(30.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = onStop,
                    enabled = enabled && (readerState.isPlaying || readerState.isPaused),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Detener",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                speedOptions.forEach { (rate, label) ->
                    val selected = kotlin.math.abs(readerState.speechRate - rate) < 0.05f
                    FilterChip(
                        selected = selected,
                        enabled = enabled,
                        onClick = { onSpeechRateChange(rate) },
                        label = { Text(label) },
                    )
                }
            }

            Text(
                text = "Cuando estés en el bus, el botón de pausa/reproducir de tus audífonos Bluetooth pausará o reanudará esta lectura justo donde quedaste.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
