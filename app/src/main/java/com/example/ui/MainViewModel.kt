package com.example.ui

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.OidoBtApplication
import com.example.data.AppSettings
import com.example.data.AudioEventLog
import com.example.data.BluetoothAudioState
import com.example.data.CleanupResult
import com.example.data.EventOutcome
import com.example.data.MessageKind
import com.example.data.PlaybackStatus
import com.example.data.RecentVoiceNoteItem
import com.example.data.VoiceNoteScanStats
import com.example.reader.DocumentReaderState
import com.example.service.WhatsAppAudioListenerService
import com.example.service.WhatsAppNotificationParser
import com.example.update.ApkDownloadResult
import com.example.update.AppUpdateCheckResult
import com.example.update.RemoteAppUpdate
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SimulationKind {
    TEXT,
    VOICE_NOTE,
    PHONE_CALL,
    WHATSAPP_CALL,
}

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersionName: String) : AppUpdateUiState
    data class UpdateAvailable(val update: RemoteAppUpdate) : AppUpdateUiState
    data class Downloading(
        val versionName: String,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateUiState
    data class ReadyToInstall(
        val versionName: String,
        val apkFile: File,
        val needsInstallPermission: Boolean,
    ) : AppUpdateUiState
    data class Error(val message: String) : AppUpdateUiState
}

data class PermissionSnapshot(
    val notificationListenerGranted: Boolean = false,
    val allFilesAccessGranted: Boolean = false,
    val safFolderGranted: Boolean = false,
    val bluetoothConnectGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val callScreeningRoleGranted: Boolean = true,
    val contactsGranted: Boolean = false,
    val usageAccessGranted: Boolean = false,
) {
    val hasAnyVoiceNoteStorageAccess: Boolean
        get() = allFilesAccessGranted || safFolderGranted
}

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val bluetoothState: BluetoothAudioState = BluetoothAudioState(),
    val playbackStatus: PlaybackStatus = PlaybackStatus.Idle,
    val events: List<AudioEventLog> = emptyList(),
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val scanStats: VoiceNoteScanStats = VoiceNoteScanStats(),
    val isScanning: Boolean = false,
    val isCleaning: Boolean = false,
    val lastManualCleanupMessage: String? = null,
    val nowMs: Long = System.currentTimeMillis(),
    val simulationCountdownSec: Int = 0,
    val pendingCount: Int = 0,
    val pendingCountdownSec: Int = 0,
    val recentVoiceNotes: List<RecentVoiceNoteItem> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as OidoBtApplication).container
    private val prefsRepo = container.preferencesRepository
    private val storageManager = container.storageManager
    private val bluetoothMonitor = container.bluetoothMonitor
    private val playbackManager = container.playbackManager
    private val logStore = container.activityLogStore
    private val cleanupScheduler = container.cleanupScheduler
    private val messageProcessor = container.messageProcessor
    private val documentReaderController = container.documentReaderController
    private val appUpdateManager = container.appUpdateManager

    val docReaderState: StateFlow<DocumentReaderState> = documentReaderController.state

    private val _updateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()
    private var pendingRemoteUpdate: RemoteAppUpdate? = null
    private var updateDownloadJob: Job? = null

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    private val _scanStats = MutableStateFlow(VoiceNoteScanStats())
    private val _isScanning = MutableStateFlow(false)
    private val _isCleaning = MutableStateFlow(false)
    private val _cleanupBanner = MutableStateFlow<String?>(null)
    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    private val _simulationCountdown = MutableStateFlow(0)
    private val _recentVoiceNotes = MutableStateFlow<List<RecentVoiceNoteItem>>(emptyList())

    private val baseState = combine(
        prefsRepo.settingsFlow,
        bluetoothMonitor.state,
        logStore.playbackStatus,
        logStore.events,
        _permissions,
    ) { settings, bt, playback, events, perms ->
        MainUiState(
            settings = settings,
            bluetoothState = bt,
            playbackStatus = playback,
            events = events,
            permissions = perms,
        )
    }

    private val extraState = combine(
        _scanStats,
        _isScanning,
        _isCleaning,
        _cleanupBanner,
        _nowMs,
        _simulationCountdown,
        logStore.pendingCount,
        logStore.pendingCountdownSec,
        _recentVoiceNotes,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ExtraState(
            scan = values[0] as VoiceNoteScanStats,
            scanning = values[1] as Boolean,
            cleaning = values[2] as Boolean,
            banner = values[3] as String?,
            now = values[4] as Long,
            countdown = values[5] as Int,
            pendingCount = values[6] as Int,
            pendingCountdown = values[7] as Int,
            recentVoiceNotes = values[8] as List<RecentVoiceNoteItem>,
        )
    }

    val uiState: StateFlow<MainUiState> = combine(baseState, extraState) { base, extra ->
        base.copy(
            scanStats = extra.scan,
            isScanning = extra.scanning,
            isCleaning = extra.cleaning,
            lastManualCleanupMessage = extra.banner,
            nowMs = extra.now,
            simulationCountdownSec = extra.countdown,
            pendingCount = extra.pendingCount,
            pendingCountdownSec = extra.pendingCountdown,
            recentVoiceNotes = extra.recentVoiceNotes,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(),
    )

    private data class ExtraState(
        val scan: VoiceNoteScanStats,
        val scanning: Boolean,
        val cleaning: Boolean,
        val banner: String?,
        val now: Long,
        val countdown: Int,
        val pendingCount: Int,
        val pendingCountdown: Int,
        val recentVoiceNotes: List<RecentVoiceNoteItem>,
    )

    init {
        refreshPermissionsAndStorage()
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                _nowMs.value = System.currentTimeMillis()
            }
        }
    }

    fun refreshPermissionsAndStorage(bluetoothConnectGranted: Boolean? = null) {
        viewModelScope.launch {
            val settings = prefsRepo.getCurrentSettings()
            val ctx = getApplication<Application>()
            val notifGranted = WhatsAppAudioListenerService.isNotificationAccessEnabled(ctx)
            val allFiles = storageManager.hasAllFilesAccess()
            val safGranted = storageManager.hasSafAccess(settings.safTreeUri)
            val btGranted = bluetoothConnectGranted ?: _permissions.value.bluetoothConnectGranted
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val batteryIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pm.isIgnoringBatteryOptimizations(ctx.packageName)
            } else {
                true
            }
            val callScreeningGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = ctx.getSystemService(RoleManager::class.java)
                roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
            } else {
                true
            }
            val contactsGranted = ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.READ_CONTACTS,
            ) == PackageManager.PERMISSION_GRANTED
            val usageAccessGranted = com.example.audio.WhatsAppForegroundMonitor.hasUsageStatsAccess(ctx)

            com.example.service.OidoBtKeepAliveService.sync(ctx, settings.serviceEnabled)

            _permissions.value = PermissionSnapshot(
                notificationListenerGranted = notifGranted,
                allFilesAccessGranted = allFiles,
                safFolderGranted = safGranted,
                bluetoothConnectGranted = btGranted,
                ignoringBatteryOptimizations = batteryIgnored,
                callScreeningRoleGranted = callScreeningGranted,
                contactsGranted = contactsGranted,
                usageAccessGranted = usageAccessGranted,
            )
            bluetoothMonitor.refresh()
            refreshUpdateInstallPermission()
            scanStorageInternal(settings)
        }
    }

    private fun refreshUpdateInstallPermission() {
        val current = _updateState.value
        if (current is AppUpdateUiState.ReadyToInstall) {
            val needsPermission = !appUpdateManager.canInstallPackages()
            if (current.needsInstallPermission != needsPermission) {
                _updateState.value = current.copy(needsInstallPermission = needsPermission)
            }
        }
    }

    fun scanStorage() {
        viewModelScope.launch {
            val settings = prefsRepo.getCurrentSettings()
            scanStorageInternal(settings)
        }
    }

    private suspend fun scanStorageInternal(settings: AppSettings) {
        _isScanning.value = true
        try {
            _scanStats.value = storageManager.scanVoiceNotes(
                retentionHours = settings.cleanupRetentionHours,
                safTreeUri = settings.safTreeUri,
            )
            _recentVoiceNotes.value = storageManager.listRecentVoiceNotes(
                safTreeUri = settings.safTreeUri,
            )
        } finally {
            _isScanning.value = false
        }
    }

    fun runCleanupNow() {
        viewModelScope.launch {
            _isCleaning.value = true
            _cleanupBanner.value = null
            try {
                val settings = prefsRepo.getCurrentSettings()
                val result: CleanupResult = storageManager.cleanupOldVoiceNotes(
                    retentionHours = settings.cleanupRetentionHours,
                    safTreeUri = settings.safTreeUri,
                )
                prefsRepo.recordCleanup(result)
                _nowMs.value = result.timestampMs
                scanStorageInternal(settings.copy(lastCleanupTimestampMs = result.timestampMs))
                _cleanupBanner.value = if (result.deletedCount > 0) {
                    "Se eliminaron ${result.deletedCount} notas .opus (${formatMb(result.freedBytes)} liberados)."
                } else {
                    "Todo limpio: no había notas más antiguas que ${settings.cleanupRetentionHours}h."
                }
            } finally {
                _isCleaning.value = false
            }
        }
    }

    fun dismissCleanupBanner() {
        _cleanupBanner.value = null
    }

    fun onSafTreeSelected(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            storageManager.persistSafPermission(uri)
            prefsRepo.setSafTreeUri(uri.toString())
            refreshPermissionsAndStorage()
        }
    }

    fun setServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setServiceEnabled(enabled)
            com.example.service.OidoBtKeepAliveService.sync(getApplication(), enabled)
            if (!enabled) {
                com.example.service.AutoShutdownScheduler.cancel(getApplication())
                playbackManager.stopCurrentPlayback()
                container.pendingUnreadQueue.clear()
                container.pendingUnreadQueue.clearPaused()
                logStore.setPendingCount(0)
                logStore.setPendingCountdownSec(0)
            } else {
                com.example.service.AutoShutdownScheduler.schedule(getApplication())
                messageProcessor.flushPausedMessagesAfterEnable()
            }
        }
    }

    fun setMuteWhatsAppNotifications(muted: Boolean) {
        viewModelScope.launch {
            prefsRepo.setMuteWhatsAppNotifications(muted)
            if (muted) {
                playbackManager.stopCurrentPlayback()
            }
        }
    }

    fun setOnlyWhenBluetoothConnected(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOnlyWhenBluetoothConnected(enabled) }
    }

    fun setReadPendingOnBluetoothConnect(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setReadPendingOnBluetoothConnect(enabled) }
    }

    fun setAnnounceIncomingCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAnnounceIncomingCalls(enabled) }
    }

    fun setReadTextMessages(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setReadTextMessages(enabled) }
    }

    fun setPlayVoiceNotes(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPlayVoiceNotes(enabled) }
    }

    fun setAnnounceVoiceNoteFallback(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAnnounceVoiceNoteFallback(enabled) }
    }

    fun setAnnounceSenderName(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAnnounceSenderName(enabled) }
    }

    fun setStopReadingWhenWhatsAppOpens(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setStopReadingWhenWhatsAppOpens(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsRepo.setSpeechRate(rate) }
    }

    fun setVoiceNoteWaitTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { prefsRepo.setVoiceNoteWaitTimeoutSeconds(seconds) }
    }

    // --- Reenvío por correo ---

    fun setForwardToEmailEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setForwardToEmailEnabled(enabled) }
    }

    fun setForwardEmailAddress(address: String) {
        viewModelScope.launch { prefsRepo.setForwardEmailAddress(address) }
    }

    fun setAutoCancelWhatsAppNotification(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoCancelWhatsAppNotification(enabled) }
    }

    // --- Reenvío OCULTO (Whatabot / Telegram) ---

    fun setForwardToWhatsAppEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setForwardToWhatsAppEnabled(enabled) }
    }

    fun setForwardWhatsAppPhone(phone: String) {
        viewModelScope.launch { prefsRepo.setForwardWhatsAppPhone(phone) }
    }

    fun setHiddenForwardType(type: String) {
        viewModelScope.launch { prefsRepo.setHiddenForwardType(type) }
    }

    fun setHiddenTelegramToken(token: String) {
        viewModelScope.launch { prefsRepo.setHiddenTelegramToken(token) }
    }

    fun setHiddenTelegramChatId(chatId: String) {
        viewModelScope.launch { prefsRepo.setHiddenTelegramChatId(chatId) }
    }

    // --- Reenvío VISIBLE (Whatabot #1 en Inicio / Telegram) ---

    fun setVisibleForwardEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVisibleForwardEnabled(enabled) }
    }

    fun setVisibleForwardType(type: String) {
        viewModelScope.launch { prefsRepo.setVisibleForwardType(type) }
    }

    fun setVisibleWhatsAppPhone(phone: String) {
        viewModelScope.launch { prefsRepo.setVisibleWhatsAppPhone(phone) }
    }

    fun setVisibleTelegramToken(token: String) {
        viewModelScope.launch { prefsRepo.setVisibleTelegramToken(token) }
    }

    fun setVisibleTelegramChatId(chatId: String) {
        viewModelScope.launch { prefsRepo.setVisibleTelegramChatId(chatId) }
    }

    fun setWhatabotApiKey(apiKey: String) {
        container.secureCredentialStore.whatabotApiKey = apiKey
    }

    fun currentWhatabotApiKeySet(): Boolean = container.secureCredentialStore.hasWhatabotApiKey()

    /** Correo remitente + contraseña de aplicación SMTP, guardados cifrados (no en DataStore). */
    fun setSmtpCredentials(senderEmail: String, appPassword: String, host: String, port: Int) {
        val store = container.secureCredentialStore
        store.senderEmail = senderEmail
        store.senderAppPassword = appPassword
        store.smtpHost = host.ifBlank { com.example.email.SecureCredentialStore.DEFAULT_SMTP_HOST }
        store.smtpPort = port
    }

    fun currentSmtpSenderEmail(): String = container.secureCredentialStore.senderEmail
    fun currentSmtpHost(): String = container.secureCredentialStore.smtpHost
    fun currentSmtpPort(): Int = container.secureCredentialStore.smtpPort
    fun hasSmtpCredentials(): Boolean = container.secureCredentialStore.hasCredentials()

    // --- Contraseña de Ajustes ---

    /** true si la contraseña dada coincide (o si no hay ninguna contraseña configurada). */
    fun verifySettingsPassword(password: String): Boolean =
        com.example.security.SettingsPasswordManager.verify(password, uiState.value.settings.settingsPasswordHash)

    fun isSettingsPasswordSet(): Boolean =
        com.example.security.SettingsPasswordManager.isPasswordSet(uiState.value.settings.settingsPasswordHash)

    /** Define o cambia la contraseña. Pasa cadena vacía para quitarla. */
    fun setSettingsPassword(newPassword: String) {
        viewModelScope.launch {
            prefsRepo.setSettingsPasswordHash(com.example.security.SettingsPasswordManager.hash(newPassword))
        }
    }

    fun setAutoCleanupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoCleanupEnabled(enabled)
            cleanupScheduler.syncSchedule(enabled)
        }
    }

    fun setCleanupRetentionHours(hours: Int) {
        viewModelScope.launch {
            prefsRepo.setCleanupRetentionHours(hours)
            val updated = prefsRepo.getCurrentSettings()
            scanStorageInternal(updated)
        }
    }

    fun testTextToSpeech() {
        viewModelScope.launch {
            val settings = prefsRepo.getCurrentSettings()
            val sample = if (settings.announceSenderName) {
                "Mensaje de Carlos: Ya voy llegando en camino, nos vemos en cinco minutos."
            } else {
                "Ya voy llegando en camino, nos vemos en cinco minutos."
            }
            playbackManager.enqueueTextMessage(
                sender = "Prueba de voz",
                spokenText = sample,
                speechRate = settings.speechRate,
                boostVolumeIfZero = !settings.onlyWhenBluetoothConnected,
            )
            logStore.addEvent(
                sender = "Prueba de voz",
                preview = sample,
                kind = MessageKind.TEST,
                outcome = EventOutcome.READ_TTS,
                detail = bluetoothMonitor.state.value.deviceName ?: "Altavoz / Audífonos",
            )
        }
    }

    fun stopPlayback() {
        playbackManager.stopCurrentPlayback()
    }

    fun playVoiceNoteItem(item: RecentVoiceNoteItem) {
        viewModelScope.launch {
            val settings = prefsRepo.getCurrentSettings()
            playbackManager.enqueueVoiceNote(
                sender = "Nota en carpeta",
                introText = null,
                source = item.source,
                speechRate = settings.speechRate,
            )
        }
    }

    fun flushPendingNow() {
        WhatsAppAudioListenerService.flushPendingNow()
    }

    fun clearPendingQueue() {
        container.pendingUnreadQueue.clear()
        logStore.setPendingCount(0)
        logStore.setPendingCountdownSec(0)
    }

    fun clearActivityLog() {
        logStore.clearEvents()
    }

    fun loadDocumentUri(uri: Uri?) {
        if (uri != null) {
            documentReaderController.loadFromUri(uri)
        }
    }

    fun updateDocumentText(text: String, title: String? = null) {
        documentReaderController.updateText(text, title)
    }

    fun clearDocument() {
        documentReaderController.clearDocument()
    }

    fun toggleDocumentPlayPause() {
        documentReaderController.togglePlayPause()
    }

    fun stopDocumentPlayback() {
        documentReaderController.stop()
    }

    fun skipDocumentNext() {
        documentReaderController.skipNext()
    }

    fun skipDocumentPrevious() {
        documentReaderController.skipPrevious()
    }

    fun jumpDocumentChunk(index: Int) {
        documentReaderController.jumpToChunk(index)
    }

    fun setDocumentSpeechRate(rate: Float) {
        documentReaderController.setSpeechRate(rate)
    }

    fun dismissDocumentError() {
        documentReaderController.dismissError()
    }

    fun simulateIncomingEvent(
        sender: String,
        body: String,
        kind: SimulationKind,
        delaySeconds: Int,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (delaySeconds > 0) {
                for (sec in delaySeconds downTo 1) {
                    _simulationCountdown.value = sec
                    delay(1000L)
                }
            }
            _simulationCountdown.value = 0

            val resolvedSender = sender.trim().ifEmpty { "Mamá" }
            val parsed = when (kind) {
                SimulationKind.PHONE_CALL -> WhatsAppNotificationParser.parseRawCall(
                    packageName = "com.google.android.dialer",
                    rawCaller = resolvedSender,
                    rawBody = "Llamada entrante",
                    postTime = System.currentTimeMillis(),
                )
                SimulationKind.WHATSAPP_CALL -> WhatsAppNotificationParser.parseRawCall(
                    packageName = "com.whatsapp",
                    rawCaller = resolvedSender,
                    rawBody = "Llamada entrante",
                    postTime = System.currentTimeMillis(),
                )
                SimulationKind.VOICE_NOTE -> WhatsAppNotificationParser.parseRaw(
                    packageName = "com.whatsapp",
                    rawSender = resolvedSender,
                    rawBody = "🎤 Mensaje de voz (0:15)",
                    postTime = System.currentTimeMillis(),
                )
                SimulationKind.TEXT -> WhatsAppNotificationParser.parseRaw(
                    packageName = "com.whatsapp",
                    rawSender = resolvedSender,
                    rawBody = body.trim().ifEmpty { "Hola, ¿ya vienes en camino?" },
                    postTime = System.currentTimeMillis(),
                )
            } ?: return@launch

            if (kind == SimulationKind.VOICE_NOTE) {
                var spawnedFile: java.io.File? = null
                val spawnJob = launch {
                    delay(1200L)
                    spawnedFile = storageManager.spawnTestOpusFromExisting()
                }
                messageProcessor.process(parsed)
                spawnJob.join()

                val latestOutcome = logStore.events.value.firstOrNull()?.outcome
                if (latestOutcome == EventOutcome.ANNOUNCED_VOICE_NOTE_ONLY) {
                    val sampleAudio = playbackManager.synthesizeSampleAudioFile(
                        "Prueba de reproducción multimedia en tus audífonos.",
                    )
                    if (sampleAudio != null) {
                        playbackManager.enqueueVoiceNote(
                            sender = resolvedSender,
                            introText = null,
                            source = com.example.data.VoiceNoteSource.FileSource(sampleAudio),
                            speechRate = uiState.value.settings.speechRate,
                        )
                        launch {
                            delay(20_000L)
                            runCatching { sampleAudio.delete() }
                        }
                    }
                }
                spawnedFile?.let { file ->
                    launch {
                        delay(30_000L)
                        runCatching { file.delete() }
                    }
                }
            } else {
                messageProcessor.process(parsed)
            }
        }
    }

    fun buildNotificationAccessIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    fun buildAllFilesAccessIntent(): Intent {
        val pkg = getApplication<Application>().packageName
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$pkg"),
            )
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
    }

    fun buildBatteryOptimizationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }

    fun buildUsageAccessSettingsIntent(): Intent {
        return com.example.audio.WhatsAppForegroundMonitor.buildUsageAccessSettingsIntent(getApplication())
    }

    fun buildCallScreeningRoleIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = getApplication<Application>().getSystemService(RoleManager::class.java)
            ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
        return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
    }

    fun checkForUpdates(@Suppress("UNUSED_PARAMETER") rawUrl: String = com.example.update.AppUpdateParser.DEFAULT_UPDATE_REPO) {
        val repo = com.example.update.AppUpdateParser.DEFAULT_UPDATE_REPO
        updateDownloadJob?.cancel()
        viewModelScope.launch {
            prefsRepo.setUpdateFeedUrl(repo)
            _updateState.value = AppUpdateUiState.Checking
            when (val result = appUpdateManager.checkForUpdate(repo)) {
                is AppUpdateCheckResult.UpToDate -> {
                    pendingRemoteUpdate = null
                    _updateState.value = AppUpdateUiState.UpToDate(result.currentVersionName)
                }
                is AppUpdateCheckResult.UpdateAvailable -> {
                    pendingRemoteUpdate = result.update
                    _updateState.value = AppUpdateUiState.UpdateAvailable(result.update)
                }
                is AppUpdateCheckResult.Error -> {
                    _updateState.value = AppUpdateUiState.Error(result.message)
                }
            }
        }
    }

    fun downloadUpdate() {
        val target = pendingRemoteUpdate ?: return
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _updateState.value = AppUpdateUiState.Downloading(
                versionName = target.versionName,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = -1L,
            )
            when (
                val result = appUpdateManager.downloadApk(target.apkUrl) { percent, downloaded, total ->
                    _updateState.value = AppUpdateUiState.Downloading(
                        versionName = target.versionName,
                        progressPercent = percent,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                    )
                }
            ) {
                is ApkDownloadResult.Success -> {
                    val needsPermission = !appUpdateManager.canInstallPackages()
                    _updateState.value = AppUpdateUiState.ReadyToInstall(
                        versionName = target.versionName,
                        apkFile = result.apkFile,
                        needsInstallPermission = needsPermission,
                    )
                    if (!needsPermission) {
                        appUpdateManager.launchInstaller(result.apkFile)
                    }
                }
                is ApkDownloadResult.Error -> {
                    _updateState.value = AppUpdateUiState.Error(result.message)
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        val target = pendingRemoteUpdate
        _updateState.value = if (target != null) {
            AppUpdateUiState.UpdateAvailable(target)
        } else {
            AppUpdateUiState.Idle
        }
    }

    fun installDownloadedUpdate() {
        val current = _updateState.value
        if (current !is AppUpdateUiState.ReadyToInstall) return
        if (!appUpdateManager.canInstallPackages()) {
            _updateState.value = current.copy(needsInstallPermission = true)
            return
        }
        val launched = appUpdateManager.launchInstaller(current.apkFile)
        if (!launched) {
            _updateState.value = AppUpdateUiState.Error(
                "No se pudo abrir el instalador de Android para este archivo.",
            )
        }
    }

    fun buildUnknownSourcesIntent(): Intent = appUpdateManager.buildUnknownSourcesIntent()

    fun dismissUpdateMessage() {
        _updateState.value = AppUpdateUiState.Idle
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 0.1) String.format("%.1f MB", mb) else "${bytes / 1024} KB"
    }
}
