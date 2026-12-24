package com.example.service

import android.app.Notification
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.example.OidoBtApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

class WhatsAppAudioListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deduplicator = NotificationDeduplicator()
    private var btObserverJob: Job? = null
    private var settingsObserverJob: Job? = null
    private var pendingFlushJob: Job? = null
    private var bluetoothReceiver: BroadcastReceiver? = null
    @Volatile
    private var listenerBound = false

    override fun onCreate() {
        super.onCreate()
        activeInstance = WeakReference(this)
        val app = application as? OidoBtApplication ?: return
        ensureObserversActive(app)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        listenerBound = true
        activeInstance = WeakReference(this)
        val app = application as? OidoBtApplication ?: return
        app.container.activityLogStore.setListenerConnected(true)
        ensureObserversActive(app)
        seedExistingUnreadIfDisconnected(app)
        serviceScope.launch {
            val settings = app.container.preferencesRepository.getCurrentSettings()
            OidoBtKeepAliveService.sync(this@WhatsAppAudioListenerService, settings.serviceEnabled)
            if (settings.serviceEnabled &&
                settings.onlyWhenBluetoothConnected &&
                settings.readPendingOnBluetoothConnect &&
                app.container.bluetoothMonitor.isBluetoothAudioConnected()
            ) {
                schedulePendingFlush(app, INITIAL_CONNECTED_FLUSH_DELAY_MS)
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        listenerBound = false
        unregisterBluetoothReceiver()
        btObserverJob?.cancel()
        btObserverJob = null
        settingsObserverJob?.cancel()
        settingsObserverJob = null
        pendingFlushJob?.cancel()
        pendingFlushJob = null
        (application as? OidoBtApplication)?.container?.activityLogStore?.apply {
            setListenerConnected(false)
            setPendingCountdownSec(0)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
            isNotificationAccessEnabled(this)
        ) {
            runCatching {
                requestRebind(ComponentName(this, WhatsAppAudioListenerService::class.java))
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val app = application as? OidoBtApplication ?: return
        listenerBound = true
        activeInstance = WeakReference(this)
        ensureObserversActive(app)

        val primaryParsed = WhatsAppNotificationParser.parse(sbn)
        if (primaryParsed == null) {
            if (WhatsAppNotificationParser.isEndedOrOngoingCallNotification(sbn)) {
                app.container.playbackManager.stopCallAnnouncement(
                    sbn.key ?: "",
                    reason = "Llamada finalizada en notificación",
                )
                if (sbn.packageName !in WhatsAppNotificationParser.SUPPORTED_PACKAGES &&
                    !OidoBtKeepAliveService.isTelephonyRinging()
                ) {
                    app.container.playbackManager.stopCallScreeningAnnouncements(
                        reason = "Notificación de llamada finalizada",
                    )
                }
            }
            return
        }

        val sbnKey = sbn.key ?: ""
        val sbnPostTime = sbn.postTime
        if (app.container.pendingUnreadQueue.isMessageHandled(primaryParsed.dedupKey) ||
            !deduplicator.shouldProcess(primaryParsed.dedupKey)
        ) {
            return
        }

        if (primaryParsed !is ParsedWhatsAppMessage.IncomingCall) {
            val olderBatchItems = WhatsAppNotificationParser.parseAllForPending(sbn).dropLast(1)
            for (older in olderBatchItems) {
                if (!app.container.pendingUnreadQueue.isMessageHandled(older.parsed.dedupKey)) {
                    app.container.pendingUnreadQueue.markHandled(sbnKey, sbnPostTime, older.parsed.dedupKey)
                }
            }
        }

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "android::IncomingNotificationWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(60_000L)
        }

        serviceScope.launch {
            try {
                app.container.messageProcessor.process(
                    parsed = primaryParsed,
                    sbnKey = sbnKey,
                    arrivedAtMs = sbnPostTime,
                    allowPendingQueue = true,
                    sbnPostTimeMs = sbnPostTime,
                )
                maybeAutoCancelNotification(app, primaryParsed, sbnKey)
            } finally {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
            }
        }
    }

    private suspend fun maybeAutoCancelNotification(
        app: OidoBtApplication,
        parsed: ParsedWhatsAppMessage,
        sbnKey: String,
    ) {
        if (parsed is ParsedWhatsAppMessage.IncomingCall) return
        if (sbnKey.isBlank()) return
        val settings = app.container.preferencesRepository.getCurrentSettings()
        if (!settings.autoCancelWhatsAppNotification) return
        runCatching { cancelNotification(sbnKey) }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int,
    ) {
        handleNotificationRemoved(sbn, reason)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        handleNotificationRemoved(sbn, REASON_CANCEL)
    }

    private fun handleNotificationRemoved(sbn: StatusBarNotification?, reason: Int) {
        if (sbn == null) return
        if (!WhatsAppNotificationParser.isSupportedCallOrMessagePackage(sbn.packageName) &&
            sbn.notification?.category != Notification.CATEGORY_CALL &&
            sbn.notification?.fullScreenIntent == null
        ) {
            return
        }
        val app = application as? OidoBtApplication ?: return
        val key = sbn.key ?: return
        app.container.playbackManager.stopCallAnnouncement(key, reason = "Notificación cerrada")
        if (sbn.packageName !in WhatsAppNotificationParser.SUPPORTED_PACKAGES &&
            !OidoBtKeepAliveService.isTelephonyRinging()
        ) {
            app.container.playbackManager.stopCallScreeningAnnouncements(
                reason = "Notificación de llamada cerrada",
            )
        }

        if (sbn.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES) {
            if (reason == REASON_CANCEL_ALL) {
                app.container.pendingUnreadQueue.clear()
                app.container.pendingUnreadQueue.clearPaused()
                app.container.activityLogStore.setPendingCount(0)
                return
            }
            if (reason == REASON_APP_CANCEL_ALL) {
                app.container.pendingUnreadQueue.clear()
                app.container.activityLogStore.setPendingCount(0)
                serviceScope.launch {
                    delay(250L)
                    val stillHasWhatsApp = runCatching {
                        activeNotifications?.any {
                            it.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES &&
                                ((it.notification?.flags ?: 0) and Notification.FLAG_GROUP_SUMMARY) == 0
                        } == true
                    }.getOrDefault(true)
                    if (!stillHasWhatsApp) {
                        app.container.playbackManager.cancelAllActiveMessages()
                    }
                }
                return
            }
            if (com.example.audio.MessageReadStopPolicy.shouldStopImmediately(reason)) {
                app.container.playbackManager.cancelMessageForNotificationKey(
                    notificationKey = key,
                    reason = "Notificación tocada",
                )
            } else if (com.example.audio.MessageReadStopPolicy.shouldStopAfterRecheck(reason)) {
                serviceScope.launch {
                    delay(250L)
                    val stillActive = runCatching {
                        activeNotifications?.any { it.key == key } == true
                    }.getOrDefault(false)
                    if (!stillActive) {
                        app.container.playbackManager.cancelMessageForNotificationKey(
                            notificationKey = key,
                            reason = "Chat abierto en WhatsApp",
                        )
                    }
                }
            }
            val parsedItems = WhatsAppNotificationParser.parseAllForPending(sbn)
            if (reason == REASON_CLICK || reason == REASON_CANCEL) {
                app.container.pendingUnreadQueue.removePausedForKey(key)
                parsedItems.forEach { item ->
                    app.container.pendingUnreadQueue.removePausedForSender(
                        packageName = item.parsed.packageName,
                        sender = item.parsed.sender,
                    )
                }
            }
            val shouldCheckRemoval = reason != REASON_LISTENER_CANCEL && reason != REASON_ERROR
            if (shouldCheckRemoval) {
                val activeSenderKeys = if (reason == REASON_CLICK || reason == REASON_CANCEL) {
                    null
                } else {
                    runCatching { buildActiveMatchData(activeNotifications?.toList())?.second }.getOrNull()
                }

                val senderStillActive = activeSenderKeys != null && parsedItems.any { item ->
                    "${item.parsed.packageName}|${item.parsed.sender}" in activeSenderKeys
                }

                if (!senderStillActive) {
                    app.container.pendingUnreadQueue.removeForNotificationKey(key)
                    parsedItems.forEach { item ->
                        if (reason == REASON_CLICK ||
                            reason == REASON_CANCEL ||
                            !app.container.pendingUnreadQueue.hasPausedDedup(item.parsed.dedupKey)
                        ) {
                            app.container.pendingUnreadQueue.markHandled(key, sbn.postTime, item.parsed.dedupKey)
                        }
                    }
                    app.container.activityLogStore.setPendingCount(app.container.pendingUnreadQueue.size())
                }
            }
        }
    }

    private fun ensureObserversActive(app: OidoBtApplication) {
        registerBluetoothReceiver(app)
        if (btObserverJob?.isActive != true) {
            startBluetoothObserver(app)
        }
        if (settingsObserverJob?.isActive != true) {
            startSettingsObserver(app)
        }
    }

    private fun registerBluetoothReceiver(app: OidoBtApplication) {
        if (bluetoothReceiver != null) return
        val filter = IntentFilter().apply {
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                app.container.bluetoothMonitor.refresh()
                serviceScope.launch {
                    delay(800L)
                    app.container.bluetoothMonitor.refresh()
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            bluetoothReceiver = receiver
        }
    }

    private fun unregisterBluetoothReceiver() {
        val receiver = bluetoothReceiver ?: return
        runCatching { unregisterReceiver(receiver) }
        bluetoothReceiver = null
    }

    private fun seedExistingUnreadIfDisconnected(app: OidoBtApplication) {
        serviceScope.launch {
            val settings = app.container.preferencesRepository.getCurrentSettings()
            if (!settings.serviceEnabled ||
                !settings.onlyWhenBluetoothConnected ||
                !settings.readPendingOnBluetoothConnect
            ) {
                return@launch
            }
            if (app.container.bluetoothMonitor.isBluetoothAudioConnected()) return@launch

            val active = runCatching { activeNotifications }.getOrNull() ?: return@launch
            for (sbn in active) {
                val parsedItems = WhatsAppNotificationParser.parseAllForPending(sbn)
                for (item in parsedItems) {
                    if (settings.muteWhatsAppNotifications &&
                        item.parsed.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES
                    ) {
                        continue
                    }
                    if (!app.container.pendingUnreadQueue.isNotificationHandled(item.sbnKey, sbn.postTime) &&
                        !app.container.pendingUnreadQueue.isMessageHandled(item.parsed.dedupKey)
                    ) {
                        app.container.pendingUnreadQueue.enqueueIfUnread(
                            sbnKey = item.sbnKey,
                            parsed = item.parsed,
                            arrivedAtMs = item.arrivedAtMs,
                        )
                    }
                }
            }
            app.container.activityLogStore.setPendingCount(app.container.pendingUnreadQueue.size())
        }
    }

    private fun startBluetoothObserver(app: OidoBtApplication) {
        btObserverJob?.cancel()
        btObserverJob = serviceScope.launch {
            var wasConnected = app.container.bluetoothMonitor.isBluetoothAudioConnected()
            app.container.bluetoothMonitor.state.collect { btState ->
                if (!wasConnected && btState.isConnected) {
                    val settings = app.container.preferencesRepository.getCurrentSettings()
                    if (settings.serviceEnabled &&
                        settings.onlyWhenBluetoothConnected &&
                        settings.readPendingOnBluetoothConnect
                    ) {
                        schedulePendingFlush(app, PENDING_CONNECT_DELAY_MS)
                    }
                } else if (!btState.isConnected) {
                    pendingFlushJob?.cancel()
                    pendingFlushJob = null
                    app.container.activityLogStore.setPendingCountdownSec(0)
                }
                wasConnected = btState.isConnected
            }
        }
    }

    private fun startSettingsObserver(app: OidoBtApplication) {
        settingsObserverJob?.cancel()
        settingsObserverJob = serviceScope.launch {
            var prevEnabled: Boolean? = null
            var prevMuted: Boolean? = null
            var prevOnlyBt: Boolean? = null
            app.container.preferencesRepository.settingsFlow.collect { settings ->
                OidoBtKeepAliveService.sync(this@WhatsAppAudioListenerService, settings.serviceEnabled)
                val turnedOn = prevEnabled == false && settings.serviceEnabled
                val unmuted = prevMuted == true && !settings.muteWhatsAppNotifications
                val switchedToSpeaker = prevOnlyBt == true && !settings.onlyWhenBluetoothConnected
                prevEnabled = settings.serviceEnabled
                prevMuted = settings.muteWhatsAppNotifications
                prevOnlyBt = settings.onlyWhenBluetoothConnected

                if (switchedToSpeaker) {
                    pendingFlushJob?.cancel()
                    pendingFlushJob = null
                    app.container.pendingUnreadQueue.clear()
                    app.container.activityLogStore.setPendingCount(0)
                    app.container.activityLogStore.setPendingCountdownSec(0)
                }

                if (turnedOn && settings.serviceEnabled) {
                    flushStillActiveOnEnable(app)
                } else if (unmuted &&
                    settings.serviceEnabled &&
                    !settings.muteWhatsAppNotifications &&
                    settings.onlyWhenBluetoothConnected &&
                    settings.readPendingOnBluetoothConnect &&
                    app.container.bluetoothMonitor.isBluetoothAudioConnected()
                ) {
                    schedulePendingFlush(app, INITIAL_CONNECTED_FLUSH_DELAY_MS)
                }
            }
        }
    }

    private fun flushStillActiveOnEnable(app: OidoBtApplication) {
        pendingFlushJob?.cancel()
        pendingFlushJob = serviceScope.launch {
            app.container.messageProcessor.flushPausedMessagesAfterEnable()
        }
    }

    private fun schedulePendingFlush(app: OidoBtApplication, delayMs: Long) {
        pendingFlushJob?.cancel()
        pendingFlushJob = serviceScope.launch {
            val initialSettings = app.container.preferencesRepository.getCurrentSettings()
            if (!initialSettings.serviceEnabled ||
                !initialSettings.onlyWhenBluetoothConnected ||
                !initialSettings.readPendingOnBluetoothConnect
            ) {
                app.container.pendingUnreadQueue.clear()
                app.container.activityLogStore.setPendingCount(0)
                app.container.activityLogStore.setPendingCountdownSec(0)
                return@launch
            }

            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "android::PendingFlushWakeLock",
            ).apply {
                setReferenceCounted(false)
                acquire(delayMs + 20_000L)
            }
            try {
                if (delayMs >= 1000L) {
                    var remainingSec = (delayMs / 1000L).toInt()
                    while (remainingSec > 0) {
                        app.container.activityLogStore.setPendingCountdownSec(remainingSec)
                        delay(1000L)
                        if (!app.container.bluetoothMonitor.isBluetoothAudioConnected()) {
                            return@launch
                        }
                        remainingSec--
                    }
                } else if (delayMs > 0L) {
                    delay(delayMs)
                }
                app.container.activityLogStore.setPendingCountdownSec(0)

                val latestSettings = app.container.preferencesRepository.getCurrentSettings()
                if (!latestSettings.serviceEnabled ||
                    !latestSettings.onlyWhenBluetoothConnected ||
                    !latestSettings.readPendingOnBluetoothConnect
                ) {
                    app.container.pendingUnreadQueue.clear()
                    app.container.activityLogStore.setPendingCount(0)
                    return@launch
                }

                if (!app.container.bluetoothMonitor.refresh().isConnected) return@launch

                val activeList = runCatching { activeNotifications?.toList() }.getOrNull() ?: return@launch
                val activeKeys = activeList.mapNotNull { it.key }.toSet()
                val now = System.currentTimeMillis()
                val queue = app.container.pendingUnreadQueue

                val fallbackItems = activeList
                    .filter { sbn ->
                        val ageOk = (now - sbn.postTime) <= MAX_UNREAD_SHADE_AGE_MS
                        val key = sbn.key ?: ""
                        ageOk &&
                            key.isNotBlank() &&
                            !queue.isNotificationHandled(key, sbn.postTime)
                    }
                    .flatMap { sbn -> WhatsAppNotificationParser.parseAllForPending(sbn) }
                    .filter { item ->
                        (now - item.arrivedAtMs) <= MAX_UNREAD_SHADE_AGE_MS &&
                            !queue.isMessageHandled(item.parsed.dedupKey)
                    }

                app.container.messageProcessor.processPendingAfterBluetoothConnect(
                    activeNotificationKeys = activeKeys,
                    fallbackActiveItems = fallbackItems,
                )
            } finally {
                app.container.activityLogStore.setPendingCountdownSec(0)
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        unregisterBluetoothReceiver()
        serviceScope.cancel()
    }

    companion object {
        const val PENDING_CONNECT_DELAY_MS = 15_000L
        private const val INITIAL_CONNECTED_FLUSH_DELAY_MS = 2_000L
        private const val MAX_UNREAD_SHADE_AGE_MS = 6 * 3_600_000L

        @Volatile
        private var activeInstance: WeakReference<WhatsAppAudioListenerService>? = null

        fun flushPendingNow() {
            val service = activeInstance?.get() ?: return
            val app = service.application as? OidoBtApplication ?: return
            service.schedulePendingFlush(app, 0L)
        }

        fun getActiveNotificationMatchData(): Pair<Set<String>, Set<String>>? {
            val service = activeInstance?.get() ?: return null
            val activeList = runCatching { service.activeNotifications?.toList() }.getOrNull() ?: return null
            return buildActiveMatchData(activeList)
        }

        fun findActiveIncomingCallFallback(): Pair<String, ParsedWhatsAppMessage.IncomingCall>? {
            val service = activeInstance?.get() ?: return null
            val activeList = runCatching { service.activeNotifications?.toList() }.getOrNull() ?: return null
            for (sbn in activeList) {
                val parsed = WhatsAppNotificationParser.parse(sbn)
                if (parsed is ParsedWhatsAppMessage.IncomingCall) {
                    return (sbn.key ?: parsed.dedupKey) to parsed
                }
            }
            for (sbn in activeList) {
                val pkg = sbn.packageName ?: continue
                if (!WhatsAppNotificationParser.isDialerPackageName(pkg)) continue
                if (WhatsAppNotificationParser.isEndedOrOngoingCallNotification(sbn)) continue
                val notif = sbn.notification ?: continue
                val extras = notif.extras ?: continue
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)
                    ?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: continue
                val parsed = WhatsAppNotificationParser.parseRawCall(
                    packageName = pkg,
                    rawCaller = title,
                    rawBody = "Llamada entrante",
                    postTime = sbn.postTime,
                    allowAmbiguousCallingText = true,
                )
                if (parsed != null) {
                    return (sbn.key ?: parsed.dedupKey) to parsed
                }
            }
            return null
        }

        private fun buildActiveMatchData(
            activeList: List<StatusBarNotification>?,
        ): Pair<Set<String>, Set<String>>? {
            if (activeList == null) return null
            val activeKeys = activeList.mapNotNull { it.key }.toSet()
            val activeSenderKeys = mutableSetOf<String>()
            for (sbn in activeList) {
                val pkg = sbn.packageName ?: continue
                if (pkg !in WhatsAppNotificationParser.SUPPORTED_PACKAGES) continue
                val notif = sbn.notification ?: continue
                if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
                val extras = notif.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                    ?.let { WhatsAppNotificationParser.cleanSender(it) }
                if (!title.isNullOrBlank() &&
                    title.lowercase() !in setOf("whatsapp", "whatsapp business", "whatsapp web")
                ) {
                    activeSenderKeys.add("$pkg|$title")
                }
                val convTitle = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                    ?.let { WhatsAppNotificationParser.cleanSender(it) }
                if (!convTitle.isNullOrBlank()) {
                    activeSenderKeys.add("$pkg|$convTitle")
                }
                WhatsAppNotificationParser.parseAllForPending(sbn).forEach { item ->
                    activeSenderKeys.add("$pkg|${item.parsed.sender}")
                }
            }
            return activeKeys to activeSenderKeys
        }

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val pkgName = context.packageName
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            if (TextUtils.isEmpty(flat)) return false
            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(flat)
            while (colonSplitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(colonSplitter.next())
                if (componentName != null && componentName.packageName == pkgName) {
                    return true
                }
            }
            return false
        }
    }
}
