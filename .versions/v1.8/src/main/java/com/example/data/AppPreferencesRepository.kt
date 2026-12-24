package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.update.AppUpdateParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private val Context.oidoBtDataStore: DataStore<Preferences> by preferencesDataStore(name = "oidobt_prefs")

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val SERVICE_ENABLED = booleanPreferencesKey("service_enabled")
        val MUTE_WHATSAPP = booleanPreferencesKey("mute_whatsapp_notifications")
        val ONLY_BT = booleanPreferencesKey("only_when_bluetooth_connected")
        val READ_PENDING_ON_BT = booleanPreferencesKey("read_pending_on_bt_connect")
        val ANNOUNCE_CALLS = booleanPreferencesKey("announce_incoming_calls")
        val READ_TEXT = booleanPreferencesKey("read_text_messages")
        val PLAY_VOICE_NOTES = booleanPreferencesKey("play_voice_notes")
        val ANNOUNCE_VOICE_FALLBACK = booleanPreferencesKey("announce_voice_note_fallback")
        val ANNOUNCE_SENDER = booleanPreferencesKey("announce_sender_name")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val VOICE_WAIT_SECONDS = intPreferencesKey("voice_note_wait_timeout_seconds")
        val AUTO_CLEANUP_ENABLED = booleanPreferencesKey("auto_cleanup_enabled")
        val CLEANUP_RETENTION_HOURS = intPreferencesKey("cleanup_retention_hours")
        val LAST_CLEANUP_TS = longPreferencesKey("last_cleanup_timestamp_ms")
        val LAST_CLEANUP_DELETED = intPreferencesKey("last_cleanup_deleted_count")
        val LAST_CLEANUP_FREED = longPreferencesKey("last_cleanup_freed_bytes")
        val TOTAL_FREED = longPreferencesKey("total_freed_bytes")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
        val STOP_ON_WHATSAPP_OPEN = booleanPreferencesKey("stop_reading_when_whatsapp_opens")
    }

    val settingsFlow: Flow<AppSettings> = context.oidoBtDataStore.data.map { prefs ->
        AppSettings(
            serviceEnabled = prefs[Keys.SERVICE_ENABLED] ?: true,
            muteWhatsAppNotifications = prefs[Keys.MUTE_WHATSAPP] ?: false,
            onlyWhenBluetoothConnected = prefs[Keys.ONLY_BT] ?: true,
            readPendingOnBluetoothConnect = prefs[Keys.READ_PENDING_ON_BT] ?: true,
            announceIncomingCalls = prefs[Keys.ANNOUNCE_CALLS] ?: true,
            readTextMessages = prefs[Keys.READ_TEXT] ?: true,
            playVoiceNotes = prefs[Keys.PLAY_VOICE_NOTES] ?: true,
            announceVoiceNoteFallback = prefs[Keys.ANNOUNCE_VOICE_FALLBACK] ?: true,
            announceSenderName = prefs[Keys.ANNOUNCE_SENDER] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.05f,
            voiceNoteWaitTimeoutSeconds = prefs[Keys.VOICE_WAIT_SECONDS] ?: 12,
            autoCleanupEnabled = prefs[Keys.AUTO_CLEANUP_ENABLED] ?: true,
            cleanupRetentionHours = prefs[Keys.CLEANUP_RETENTION_HOURS] ?: 24,
            lastCleanupTimestampMs = prefs[Keys.LAST_CLEANUP_TS] ?: 0L,
            lastCleanupDeletedCount = prefs[Keys.LAST_CLEANUP_DELETED] ?: 0,
            lastCleanupFreedBytes = prefs[Keys.LAST_CLEANUP_FREED] ?: 0L,
            totalFreedBytes = prefs[Keys.TOTAL_FREED] ?: 0L,
            safTreeUri = prefs[Keys.SAF_TREE_URI],
            updateFeedUrl = AppUpdateParser.DEFAULT_UPDATE_REPO,
            stopReadingWhenWhatsAppOpens = prefs[Keys.STOP_ON_WHATSAPP_OPEN] ?: true,
        )
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun setServiceEnabled(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.SERVICE_ENABLED] = enabled }
    }

    suspend fun setMuteWhatsAppNotifications(muted: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.MUTE_WHATSAPP] = muted }
    }

    suspend fun setOnlyWhenBluetoothConnected(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.ONLY_BT] = enabled }
    }

    suspend fun setReadPendingOnBluetoothConnect(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.READ_PENDING_ON_BT] = enabled }
    }

    suspend fun setAnnounceIncomingCalls(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.ANNOUNCE_CALLS] = enabled }
    }

    suspend fun setReadTextMessages(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.READ_TEXT] = enabled }
    }

    suspend fun setPlayVoiceNotes(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.PLAY_VOICE_NOTES] = enabled }
    }

    suspend fun setAnnounceVoiceNoteFallback(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.ANNOUNCE_VOICE_FALLBACK] = enabled }
    }

    suspend fun setAnnounceSenderName(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.ANNOUNCE_SENDER] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.oidoBtDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setVoiceNoteWaitTimeoutSeconds(seconds: Int) {
        context.oidoBtDataStore.edit { it[Keys.VOICE_WAIT_SECONDS] = seconds.coerceIn(2, 30) }
    }

    suspend fun setAutoCleanupEnabled(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.AUTO_CLEANUP_ENABLED] = enabled }
    }

    suspend fun setCleanupRetentionHours(hours: Int) {
        context.oidoBtDataStore.edit { it[Keys.CLEANUP_RETENTION_HOURS] = hours.coerceAtLeast(1) }
    }

    suspend fun setSafTreeUri(uri: String?) {
        context.oidoBtDataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.SAF_TREE_URI)
            else it[Keys.SAF_TREE_URI] = uri
        }
    }

    suspend fun setUpdateFeedUrl(url: String) {
        context.oidoBtDataStore.edit { prefs ->
            val trimmed = url.trim()
            if (trimmed.isEmpty()) prefs.remove(Keys.UPDATE_FEED_URL)
            else prefs[Keys.UPDATE_FEED_URL] = trimmed
        }
    }

    suspend fun setStopReadingWhenWhatsAppOpens(enabled: Boolean) {
        context.oidoBtDataStore.edit { it[Keys.STOP_ON_WHATSAPP_OPEN] = enabled }
    }

    suspend fun recordCleanup(result: CleanupResult) {
        context.oidoBtDataStore.edit { prefs ->
            val currentTotal = prefs[Keys.TOTAL_FREED] ?: 0L
            prefs[Keys.LAST_CLEANUP_TS] = result.timestampMs
            prefs[Keys.LAST_CLEANUP_DELETED] = result.deletedCount
            prefs[Keys.LAST_CLEANUP_FREED] = result.freedBytes
            prefs[Keys.TOTAL_FREED] = currentTotal + result.freedBytes
        }
    }
}

class ActivityLogStore {
    private val _events = MutableStateFlow<List<AudioEventLog>>(emptyList())
    val events: StateFlow<List<AudioEventLog>> = _events.asStateFlow()

    private val _playbackStatus = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
    val playbackStatus: StateFlow<PlaybackStatus> = _playbackStatus.asStateFlow()

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private val _pendingCountdownSec = MutableStateFlow(0)
    val pendingCountdownSec: StateFlow<Int> = _pendingCountdownSec.asStateFlow()

    fun setListenerConnected(connected: Boolean) {
        _listenerConnected.value = connected
    }

    fun setPendingCount(count: Int) {
        _pendingCount.value = count.coerceAtLeast(0)
    }

    fun setPendingCountdownSec(seconds: Int) {
        _pendingCountdownSec.value = seconds.coerceAtLeast(0)
    }

    fun setPlaybackStatus(status: PlaybackStatus) {
        _playbackStatus.value = status
    }

    fun addEvent(
        sender: String,
        preview: String,
        kind: MessageKind,
        outcome: EventOutcome,
        detail: String = "",
    ) {
        val now = System.currentTimeMillis()
        val entry = AudioEventLog(
            id = now + (_events.value.size % 997),
            timestampMs = now,
            sender = sender,
            preview = preview,
            kind = kind,
            outcome = outcome,
            detail = detail,
        )
        _events.update { list -> (listOf(entry) + list).take(30) }
    }

    fun clearEvents() {
        _events.value = emptyList()
    }
}
