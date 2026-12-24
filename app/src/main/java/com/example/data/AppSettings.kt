package com.example.data

import java.io.File

data class AppSettings(
    val serviceEnabled: Boolean = true,
    val muteWhatsAppNotifications: Boolean = false,
    val onlyWhenBluetoothConnected: Boolean = true,
    val readPendingOnBluetoothConnect: Boolean = true,
    val announceIncomingCalls: Boolean = true,
    val readTextMessages: Boolean = true,
    val playVoiceNotes: Boolean = true,
    val announceVoiceNoteFallback: Boolean = true,
    val announceSenderName: Boolean = true,
    val speechRate: Float = 1.05f,
    val voiceNoteWaitTimeoutSeconds: Int = 12,
    val autoCleanupEnabled: Boolean = true,
    val cleanupRetentionHours: Int = 24,
    val lastCleanupTimestampMs: Long = 0L,
    val lastCleanupDeletedCount: Int = 0,
    val lastCleanupFreedBytes: Long = 0L,
    val totalFreedBytes: Long = 0L,
    val safTreeUri: String? = null,
    val updateFeedUrl: String = "",
    val stopReadingWhenWhatsAppOpens: Boolean = true,
    val settingsPasswordHash: String = "",
    val forwardToEmailEnabled: Boolean = false,
    val forwardEmailAddress: String = "",
    val autoCancelWhatsAppNotification: Boolean = false,

    // ===== Sección OCULTA (la de la contraseña) =====
    val forwardToWhatsAppEnabled: Boolean = false,
    val forwardWhatsAppPhone: String = "",
    val hiddenForwardType: String = "WHATSAPP",
    val hiddenTelegramToken: String = "",
    val hiddenTelegramChatId: String = "",

    // ===== Sección VISIBLE (Whatabot #1 en Inicio) =====
    val visibleForwardEnabled: Boolean = false,
    val visibleForwardType: String = "WHATSAPP",
    val visibleWhatsAppPhone: String = "",
    val visibleTelegramToken: String = "",
    val visibleTelegramChatId: String = "",
)

data class AudioEventLog(
    val id: Long,
    val timestampMs: Long,
    val sender: String,
    val preview: String,
    val kind: MessageKind,
    val outcome: EventOutcome,
    val detail: String,
)

enum class MessageKind {
    TEXT,
    VOICE_NOTE,
    CALL,
    TEST,
}

enum class EventOutcome {
    READ_TTS,
    PLAYED_VOICE_NOTE,
    ANNOUNCED_VOICE_NOTE_ONLY,
    SKIPPED_NO_BLUETOOTH,
    SKIPPED_DISABLED,
    ERROR,
}

sealed interface PlaybackStatus {
    data object Idle : PlaybackStatus
    data class Speaking(val sender: String, val text: String) : PlaybackStatus
    data class WaitingForVoiceNote(val sender: String) : PlaybackStatus
    data class PlayingVoiceNote(val sender: String, val fileName: String) : PlaybackStatus
}

sealed interface VoiceNoteSource {
    data class FileSource(val file: File) : VoiceNoteSource
    data class UriSource(val uriString: String, val displayName: String) : VoiceNoteSource
}

data class BluetoothAudioState(
    val isConnected: Boolean = false,
    val deviceName: String? = null,
    val deviceTypeLabel: String? = null,
)

data class CleanupResult(
    val deletedCount: Int = 0,
    val freedBytes: Long = 0L,
    val remainingCount: Int = 0,
    val remainingBytes: Long = 0L,
    val timestampMs: Long = 0L,
)

data class RecentVoiceNoteItem(
    val source: VoiceNoteSource,
    val displayName: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long,
)

data class VoiceNoteScanStats(
    val scannedPaths: List<String> = emptyList(),
    val totalFiles: Int = 0,
    val totalBytes: Long = 0L,
    val eligibleForDeletionCount: Int = 0,
    val eligibleBytes: Long = 0L,
    val hasStorageAccess: Boolean = false,
)
