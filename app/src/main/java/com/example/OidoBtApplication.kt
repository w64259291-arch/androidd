package com.example

import android.app.Application
import com.example.audio.AudioPlaybackManager
import com.example.audio.BluetoothAudioMonitor
import com.example.cleanup.CleanupScheduler
import com.example.data.ActivityLogStore
import com.example.data.AppPreferencesRepository
import com.example.email.EmailForwarder
import com.example.email.SecureCredentialStore
import com.example.email.WhatabotForwarder
import com.example.reader.DocumentReaderController
import com.example.service.PendingUnreadQueue
import com.example.service.WhatsAppMessageProcessor
import com.example.storage.WhatsAppStorageManager
import com.example.update.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val preferencesRepository = AppPreferencesRepository(application)
    val activityLogStore = ActivityLogStore()
    val bluetoothMonitor = BluetoothAudioMonitor(application)
    val storageManager = WhatsAppStorageManager(application)
    val playbackManager = AudioPlaybackManager(application, activityLogStore)
    val cleanupScheduler = CleanupScheduler(application)
    val pendingUnreadQueue = PendingUnreadQueue(application)
    val documentReaderController = DocumentReaderController(application)
    val appUpdateManager = AppUpdateManager(application)
    val secureCredentialStore = SecureCredentialStore(application)
    val emailForwarder = EmailForwarder(secureCredentialStore)
    val whatabotForwarder = WhatabotForwarder(secureCredentialStore)
    val messageProcessor = WhatsAppMessageProcessor(
        preferencesRepository = preferencesRepository,
        bluetoothMonitor = bluetoothMonitor,
        storageManager = storageManager,
        playbackManager = playbackManager,
        activityLogStore = activityLogStore,
        pendingUnreadQueue = pendingUnreadQueue,
        emailForwarder = emailForwarder,
        whatabotForwarder = whatabotForwarder,
    )

    init {
        activityLogStore.setPendingCount(pendingUnreadQueue.size())
    }
}

class OidoBtApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            val settings = container.preferencesRepository.settingsFlow.first()
            com.example.service.OidoBtKeepAliveService.sync(
                this@OidoBtApplication,
                settings.serviceEnabled,
            )
            if (settings.serviceEnabled) {
                com.example.service.AutoShutdownScheduler.schedule(this@OidoBtApplication)
            } else {
                com.example.service.AutoShutdownScheduler.cancel(this@OidoBtApplication)
            }
            container.cleanupScheduler.syncSchedule(settings.autoCleanupEnabled)
            if (settings.autoCleanupEnabled && settings.lastCleanupTimestampMs > 0L) {
                val elapsedMs = System.currentTimeMillis() - settings.lastCleanupTimestampMs
                if (elapsedMs >= 24 * 3_600_000L) {
                    val result = container.storageManager.cleanupOldVoiceNotes(
                        retentionHours = settings.cleanupRetentionHours,
                        safTreeUri = settings.safTreeUri,
                    )
                    container.preferencesRepository.recordCleanup(result)
                }
            }
        }
    }
}
