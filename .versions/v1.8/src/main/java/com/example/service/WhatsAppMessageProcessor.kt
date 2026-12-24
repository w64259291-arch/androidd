package com.example.service

import com.example.audio.AudioPlaybackManager
import com.example.audio.BluetoothAudioMonitor
import com.example.data.ActivityLogStore
import com.example.data.AppPreferencesRepository
import com.example.data.AppSettings
import com.example.data.EventOutcome
import com.example.data.MessageKind
import com.example.data.PlaybackStatus
import com.example.data.VoiceNoteSource
import com.example.storage.WhatsAppStorageManager

class WhatsAppMessageProcessor(
    private val preferencesRepository: AppPreferencesRepository,
    private val bluetoothMonitor: BluetoothAudioMonitor,
    private val storageManager: WhatsAppStorageManager,
    private val playbackManager: AudioPlaybackManager,
    private val activityLogStore: ActivityLogStore,
    private val pendingUnreadQueue: PendingUnreadQueue,
) {

    suspend fun process(
        parsed: ParsedWhatsAppMessage,
        sbnKey: String = "",
        arrivedAtMs: Long = System.currentTimeMillis(),
        allowPendingQueue: Boolean = true,
        sbnPostTimeMs: Long = arrivedAtMs,
    ) {
        val settings = preferencesRepository.getCurrentSettings()
        if (!settings.serviceEnabled) {
            val isCall = parsed is ParsedWhatsAppMessage.IncomingCall
            if (!isCall) {
                pendingUnreadQueue.enqueuePausedIfUnread(
                    sbnKey = sbnKey.ifBlank { "paused_${parsed.dedupKey}" },
                    parsed = parsed,
                    arrivedAtMs = arrivedAtMs,
                )
            }
            activityLogStore.addEvent(
                sender = parsed.sender,
                preview = parsed.rawText,
                kind = when (parsed) {
                    is ParsedWhatsAppMessage.VoiceNote -> MessageKind.VOICE_NOTE
                    is ParsedWhatsAppMessage.IncomingCall -> MessageKind.CALL
                    is ParsedWhatsAppMessage.TextMessage -> MessageKind.TEXT
                },
                outcome = EventOutcome.SKIPPED_DISABLED,
                detail = "Servicio pausado",
            )
            return
        }

        val isWhatsAppPackage = parsed.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES
        if (settings.muteWhatsAppNotifications && isWhatsAppPackage) {
            if (sbnKey.isNotBlank()) {
                pendingUnreadQueue.removeForNotificationKey(sbnKey)
            }
            pendingUnreadQueue.markHandled(sbnKey, sbnPostTimeMs, parsed.dedupKey)
            activityLogStore.addEvent(
                sender = parsed.sender,
                preview = parsed.rawText,
                kind = when (parsed) {
                    is ParsedWhatsAppMessage.VoiceNote -> MessageKind.VOICE_NOTE
                    is ParsedWhatsAppMessage.IncomingCall -> MessageKind.CALL
                    is ParsedWhatsAppMessage.TextMessage -> MessageKind.TEXT
                },
                outcome = EventOutcome.SKIPPED_DISABLED,
                detail = "No recibir not. WhatsApp activo",
            )
            return
        }

        if (parsed !is ParsedWhatsAppMessage.IncomingCall &&
            isWhatsAppPackage &&
            settings.stopReadingWhenWhatsAppOpens &&
            playbackManager.isWhatsAppCurrentlyInForeground()
        ) {
            if (sbnKey.isNotBlank()) {
                pendingUnreadQueue.removeForNotificationKey(sbnKey)
            }
            pendingUnreadQueue.markHandled(sbnKey, sbnPostTimeMs, parsed.dedupKey)
            activityLogStore.addEvent(
                sender = parsed.sender,
                preview = parsed.rawText,
                kind = when (parsed) {
                    is ParsedWhatsAppMessage.VoiceNote -> MessageKind.VOICE_NOTE
                    is ParsedWhatsAppMessage.IncomingCall -> MessageKind.CALL
                    is ParsedWhatsAppMessage.TextMessage -> MessageKind.TEXT
                },
                outcome = EventOutcome.SKIPPED_DISABLED,
                detail = "WhatsApp abierto en pantalla",
            )
            return
        }

        val btState = bluetoothMonitor.refresh()
        if (settings.onlyWhenBluetoothConnected && !btState.isConnected) {
            val isCall = parsed is ParsedWhatsAppMessage.IncomingCall
            val queued = !isCall &&
                allowPendingQueue &&
                settings.readPendingOnBluetoothConnect &&
                sbnKey.isNotBlank()
            if (queued) {
                pendingUnreadQueue.enqueueIfUnread(
                    sbnKey = sbnKey,
                    parsed = parsed,
                    arrivedAtMs = arrivedAtMs,
                )
                activityLogStore.setPendingCount(pendingUnreadQueue.size())
            }
            activityLogStore.addEvent(
                sender = parsed.sender,
                preview = parsed.rawText,
                kind = when (parsed) {
                    is ParsedWhatsAppMessage.VoiceNote -> MessageKind.VOICE_NOTE
                    is ParsedWhatsAppMessage.IncomingCall -> MessageKind.CALL
                    is ParsedWhatsAppMessage.TextMessage -> MessageKind.TEXT
                },
                outcome = EventOutcome.SKIPPED_NO_BLUETOOTH,
                detail = if (queued) "Pendiente para al conectar BT" else "Sin audífonos Bluetooth",
            )
            return
        }

        if (sbnKey.isNotBlank()) {
            pendingUnreadQueue.removeForNotificationKey(sbnKey)
            activityLogStore.setPendingCount(pendingUnreadQueue.size())
        }
        pendingUnreadQueue.markHandled(sbnKey, sbnPostTimeMs, parsed.dedupKey)

        if (parsed !is ParsedWhatsAppMessage.IncomingCall &&
            settings.autoCleanupEnabled &&
            settings.lastCleanupTimestampMs > 0L
        ) {
            val elapsedMs = System.currentTimeMillis() - settings.lastCleanupTimestampMs
            if (elapsedMs >= 24 * 3_600_000L) {
                val cleanup = storageManager.cleanupOldVoiceNotes(
                    retentionHours = settings.cleanupRetentionHours,
                    safTreeUri = settings.safTreeUri,
                )
                preferencesRepository.recordCleanup(cleanup)
            }
        }

        when (parsed) {
            is ParsedWhatsAppMessage.TextMessage -> {
                if (!settings.readTextMessages) return
                val spoken = if (settings.announceSenderName) {
                    "Mensaje de ${parsed.sender}: ${parsed.body}"
                } else {
                    parsed.body
                }
                playbackManager.enqueueTextMessage(
                    sender = parsed.sender,
                    spokenText = spoken,
                    speechRate = settings.speechRate,
                    boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                    notificationKey = sbnKey.takeIf { it.isNotBlank() },
                    stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
                )
                activityLogStore.addEvent(
                    sender = parsed.sender,
                    preview = parsed.body,
                    kind = MessageKind.TEXT,
                    outcome = EventOutcome.READ_TTS,
                    detail = btState.deviceName ?: "Audio directo",
                )
            }

            is ParsedWhatsAppMessage.VoiceNote -> {
                handleLiveVoiceNote(parsed, settings, btState.deviceName, arrivedAtMs, sbnKey)
            }

            is ParsedWhatsAppMessage.IncomingCall -> {
                if (!settings.announceIncomingCalls) return
                val isGenericIncoming = parsed.spokenCaller.equals("Llamada entrante", ignoreCase = true)
                val spoken = when {
                    parsed.isWhatsAppCall && parsed.isVideoCall ->
                        if (isGenericIncoming) {
                            "Videollamada de WhatsApp entrante"
                        } else {
                            "Videollamada de WhatsApp de ${parsed.spokenCaller}"
                        }
                    parsed.isWhatsAppCall ->
                        if (isGenericIncoming) {
                            "Llamada de WhatsApp entrante"
                        } else {
                            "Llamada de WhatsApp de ${parsed.spokenCaller}"
                        }
                    isGenericIncoming ->
                        "Llamada entrante"
                    else ->
                        "Llamando ${parsed.spokenCaller}"
                }
                playbackManager.enqueueCallAnnouncement(
                    callKey = sbnKey.ifBlank { parsed.dedupKey },
                    sender = parsed.sender,
                    spokenText = spoken,
                    speechRate = settings.speechRate,
                    isWhatsAppCall = parsed.isWhatsAppCall,
                    routeLabel = btState.deviceName ?: "Audio directo",
                    boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                )
            }
        }
    }

    suspend fun flushPausedMessagesAfterEnable() {
        val settings = preferencesRepository.getCurrentSettings()
        if (!settings.serviceEnabled) return

        val pausedItems = pendingUnreadQueue.drainAllPaused()
            .filter { !pendingUnreadQueue.isMessageHandled(it.parsed.dedupKey) }
        if (pausedItems.isEmpty()) return

        val btState = bluetoothMonitor.refresh()
        if (settings.onlyWhenBluetoothConnected && !btState.isConnected) {
            if (settings.readPendingOnBluetoothConnect) {
                pausedItems.forEach { item ->
                    pendingUnreadQueue.enqueueIfUnread(
                        sbnKey = item.sbnKey,
                        parsed = item.parsed,
                        arrivedAtMs = item.arrivedAtMs,
                    )
                }
                activityLogStore.setPendingCount(pendingUnreadQueue.size())
            }
            return
        }

        playPendingItems(
            pendingItems = pausedItems.sortedBy { it.arrivedAtMs },
            settings = settings,
            btStateName = if (btState.isConnected) (btState.deviceName ?: "Bluetooth") else "Altavoz",
            requireBluetoothConnected = settings.onlyWhenBluetoothConnected,
        )
    }

    suspend fun processPendingAfterBluetoothConnect(
        activeNotificationKeys: Set<String>?,
        fallbackActiveItems: List<PendingUnreadItem> = emptyList(),
        requireBluetoothConnected: Boolean = true,
    ) {
        val settings = preferencesRepository.getCurrentSettings()
        if (!settings.serviceEnabled) return
        if (requireBluetoothConnected &&
            (!settings.onlyWhenBluetoothConnected || !settings.readPendingOnBluetoothConnect)
        ) {
            pendingUnreadQueue.clear()
            activityLogStore.setPendingCount(0)
            return
        }

        val btState = bluetoothMonitor.refresh()
        if (requireBluetoothConnected && !btState.isConnected) return

        val queuedItems = pendingUnreadQueue.drainStillActive(activeNotificationKeys)
        activityLogStore.setPendingCount(pendingUnreadQueue.size())
        val seenDedupKeys = queuedItems.map { it.parsed.dedupKey }.toMutableSet()
        val extraShadeItems = fallbackActiveItems.filter { item ->
            !pendingUnreadQueue.isMessageHandled(item.parsed.dedupKey) &&
                seenDedupKeys.add(item.parsed.dedupKey)
        }
        val pendingItems = (queuedItems + extraShadeItems).sortedBy { it.arrivedAtMs }
        if (pendingItems.isEmpty()) return

        playPendingItems(
            pendingItems = pendingItems,
            settings = settings,
            btStateName = if (btState.isConnected) (btState.deviceName ?: "Bluetooth") else "Altavoz",
            requireBluetoothConnected = requireBluetoothConnected,
        )
    }

    private suspend fun playPendingItems(
        pendingItems: List<PendingUnreadItem>,
        settings: AppSettings,
        btStateName: String,
        requireBluetoothConnected: Boolean,
    ) {
        val usedOpusIds = pendingUnreadQueue.claimedVoiceNotesSnapshot().toMutableSet()
        val hasStorage = storageManager.hasAnyStorageAccess(settings.safTreeUri)

        for (item in pendingItems) {
            if (requireBluetoothConnected && !bluetoothMonitor.isBluetoothAudioConnected()) break
            if (settings.muteWhatsAppNotifications &&
                item.parsed.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES
            ) {
                continue
            }
            pendingUnreadQueue.markHandled(item.sbnKey, item.arrivedAtMs, item.parsed.dedupKey)

            when (val parsed = item.parsed) {
                is ParsedWhatsAppMessage.TextMessage -> {
                    if (!settings.readTextMessages) continue
                    val spoken = if (settings.announceSenderName) {
                        "Mensaje pendiente de ${parsed.sender}: ${parsed.body}"
                    } else {
                        parsed.body
                    }
                    playbackManager.enqueueTextMessage(
                        sender = parsed.sender,
                        spokenText = spoken,
                        speechRate = settings.speechRate,
                        boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                        notificationKey = item.sbnKey.takeIf { it.isNotBlank() },
                        stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
                    )
                    activityLogStore.addEvent(
                        sender = parsed.sender,
                        preview = parsed.body,
                        kind = MessageKind.TEXT,
                        outcome = EventOutcome.READ_TTS,
                        detail = "Pendiente • $btStateName",
                    )
                }

                is ParsedWhatsAppMessage.VoiceNote -> {
                    val source = if (settings.playVoiceNotes && hasStorage) {
                        storageManager.findVoiceNoteNearTimestamp(
                            arrivedAtMs = item.arrivedAtMs,
                            safTreeUri = settings.safTreeUri,
                            excludeIdentifiers = usedOpusIds,
                        )
                    } else {
                        null
                    }

                    if (source != null) {
                        val id = when (source) {
                            is VoiceNoteSource.FileSource -> source.file.absolutePath
                            is VoiceNoteSource.UriSource -> source.uriString
                        }
                        usedOpusIds.add(id)
                        pendingUnreadQueue.markVoiceNoteClaimed(id)
                        val intro = if (settings.announceSenderName) {
                            "Nota de voz pendiente de ${parsed.sender}"
                        } else {
                            null
                        }
                        playbackManager.enqueueVoiceNote(
                            sender = parsed.sender,
                            introText = intro,
                            source = source,
                            speechRate = settings.speechRate,
                            boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                            notificationKey = item.sbnKey.takeIf { it.isNotBlank() },
                            stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
                        )
                        val fileName = when (source) {
                            is VoiceNoteSource.FileSource -> source.file.name
                            is VoiceNoteSource.UriSource -> source.displayName
                        }
                        activityLogStore.addEvent(
                            sender = parsed.sender,
                            preview = parsed.rawText,
                            kind = MessageKind.VOICE_NOTE,
                            outcome = EventOutcome.PLAYED_VOICE_NOTE,
                            detail = "Pendiente ($fileName) • $btStateName",
                        )
                    } else if (settings.announceVoiceNoteFallback) {
                        val durationClause = parsed.durationText?.let { " de $it" } ?: ""
                        val fallbackText = if (settings.announceSenderName) {
                            "Nota de voz pendiente de ${parsed.sender}$durationClause"
                        } else {
                            "Nota de voz pendiente$durationClause"
                        }
                        playbackManager.enqueueTextMessage(
                            sender = parsed.sender,
                            spokenText = fallbackText,
                            speechRate = settings.speechRate,
                            boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                            notificationKey = item.sbnKey.takeIf { it.isNotBlank() },
                            stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
                        )
                        activityLogStore.addEvent(
                            sender = parsed.sender,
                            preview = parsed.rawText,
                            kind = MessageKind.VOICE_NOTE,
                            outcome = EventOutcome.ANNOUNCED_VOICE_NOTE_ONLY,
                            detail = "Pendiente • $btStateName",
                        )
                    }
                }

                is ParsedWhatsAppMessage.IncomingCall -> {
                    // Calls are real-time only and never read retroactively
                }
            }
        }
    }

    private suspend fun handleLiveVoiceNote(
        parsed: ParsedWhatsAppMessage.VoiceNote,
        settings: AppSettings,
        deviceName: String?,
        arrivedAtMs: Long,
        sbnKey: String,
    ) {
        val waitStartNanos = System.nanoTime()
        val notificationKey = sbnKey.takeIf { it.isNotBlank() }
        val shouldAbortWait: () -> Boolean = {
            playbackManager.wasMessageCancelledSince(notificationKey, waitStartNanos) ||
                (settings.stopReadingWhenWhatsAppOpens && playbackManager.isWhatsAppCurrentlyInForeground())
        }
        val hasAccess = storageManager.hasAnyStorageAccess(settings.safTreeUri)
        if (settings.playVoiceNotes && hasAccess) {
            val claimed = pendingUnreadQueue.claimedVoiceNotesSnapshot()
            activityLogStore.setPlaybackStatus(
                PlaybackStatus.WaitingForVoiceNote(parsed.sender),
            )
            val source = storageManager.awaitNewVoiceNote(
                timeoutSeconds = settings.voiceNoteWaitTimeoutSeconds,
                safTreeUri = settings.safTreeUri,
                arrivedAtMs = arrivedAtMs,
                excludeIdentifiers = claimed,
                shouldAbort = shouldAbortWait,
            )
            activityLogStore.setPlaybackStatus(PlaybackStatus.Idle)

            if (shouldAbortWait()) {
                return
            }

            if (source != null) {
                val id = when (source) {
                    is VoiceNoteSource.FileSource -> source.file.absolutePath
                    is VoiceNoteSource.UriSource -> source.uriString
                }
                pendingUnreadQueue.markVoiceNoteClaimed(id)
                val intro = if (settings.announceSenderName) {
                    "Nota de voz de ${parsed.sender}"
                } else {
                    null
                }
                playbackManager.enqueueVoiceNote(
                    sender = parsed.sender,
                    introText = intro,
                    source = source,
                    speechRate = settings.speechRate,
                    boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                    notificationKey = notificationKey,
                    stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
                )
                val fileName = when (source) {
                    is VoiceNoteSource.FileSource -> source.file.name
                    is VoiceNoteSource.UriSource -> source.displayName
                }
                activityLogStore.addEvent(
                    sender = parsed.sender,
                    preview = parsed.rawText,
                    kind = MessageKind.VOICE_NOTE,
                    outcome = EventOutcome.PLAYED_VOICE_NOTE,
                    detail = "$fileName • ${deviceName ?: "Bluetooth"}",
                )
                return
            }
        }

        if (shouldAbortWait()) {
            return
        }

        if (settings.announceVoiceNoteFallback) {
            val durationClause = parsed.durationText?.let { " de $it" } ?: ""
            val fallbackText = if (settings.announceSenderName) {
                "Nota de voz de ${parsed.sender}$durationClause"
            } else {
                "Nueva nota de voz$durationClause"
            }
            playbackManager.enqueueTextMessage(
                sender = parsed.sender,
                spokenText = fallbackText,
                speechRate = settings.speechRate,
                boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
                notificationKey = notificationKey,
                stopOnWhatsAppOpen = settings.stopReadingWhenWhatsAppOpens,
            )
            activityLogStore.addEvent(
                sender = parsed.sender,
                preview = parsed.rawText,
                kind = MessageKind.VOICE_NOTE,
                outcome = EventOutcome.ANNOUNCED_VOICE_NOTE_ONLY,
                detail = if (hasAccess) "Audio .opus no descargado a tiempo" else "Sin permiso de carpeta",
            )
        }
    }
}
