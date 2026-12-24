package com.example.service

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.OidoBtApplication
import com.example.R
import com.example.audio.AudioPlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OidoBtKeepAliveService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchdogJob: Job? = null
    private var ringingFallbackJob: Job? = null
    private var lastNotificationSummary: String? = null
    private var telephonyCallback: Any? = null
    @Volatile
    private var telephonyListenerRegistered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            watchdogJob?.cancel()
            ringingFallbackJob?.cancel()
            unregisterTelephonyListener()
            AutoShutdownScheduler.cancel(this)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        AutoShutdownScheduler.schedule(this)
        promoteToForeground("Listo para leer mensajes y llamadas")
        ensureTelephonyListenerRegistered()
        startWatchdog()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val app = application as? OidoBtApplication ?: return
        serviceScope.launch {
            val settings = runCatching {
                app.container.preferencesRepository.getCurrentSettings()
            }.getOrNull() ?: return@launch
            if (!settings.serviceEnabled) return@launch

            val restartIntent = Intent(this@OidoBtKeepAliveService, BootCompletedReceiver::class.java).apply {
                this.action = ACTION_RESTART_KEEP_ALIVE
            }
            val pi = PendingIntent.getBroadcast(
                this@OidoBtKeepAliveService,
                RESTART_REQUEST_CODE,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            alarmManager?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 1_200L,
                pi,
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        watchdogJob?.cancel()
        ringingFallbackJob?.cancel()
        unregisterTelephonyListener()
        serviceScope.cancel()
    }

    private fun startWatchdog() {
        if (watchdogJob?.isActive == true) return
        val app = application as? OidoBtApplication ?: return

        watchdogJob = serviceScope.launch {
            while (isActive) {
                val settings = runCatching {
                    app.container.preferencesRepository.getCurrentSettings()
                }.getOrNull()

                if (settings != null && !settings.serviceEnabled) {
                    AutoShutdownScheduler.cancel(this@OidoBtKeepAliveService)
                    ServiceCompat.stopForeground(
                        this@OidoBtKeepAliveService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE,
                    )
                    stopSelf()
                    break
                }

                if (settings?.serviceEnabled == true && AutoShutdownScheduler.isShutdownWindowNow()) {
                    val didShutdown = AutoShutdownScheduler.performShutdownIfDue(
                        context = this@OidoBtKeepAliveService,
                        forceFromAlarm = false,
                    )
                    if (didShutdown) {
                        break
                    }
                }

                ensureTelephonyListenerRegistered()
                val btState = app.container.bluetoothMonitor.refresh()
                app.container.playbackManager.ensureTtsReady()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    WhatsAppAudioListenerService.isNotificationAccessEnabled(this@OidoBtKeepAliveService) &&
                    !app.container.activityLogStore.listenerConnected.value
                ) {
                    runCatching {
                        NotificationListenerService.requestRebind(
                            ComponentName(
                                this@OidoBtKeepAliveService,
                                WhatsAppAudioListenerService::class.java,
                            ),
                        )
                    }
                }

                if (settings != null) {
                    val summary = when {
                        btState.isConnected ->
                            "Conectado a ${btState.deviceName ?: "Bluetooth"} · Esperando mensajes y llamadas"
                        settings.onlyWhenBluetoothConnected ->
                            "Esperando audífonos Bluetooth para leer"
                        else ->
                            "Modo altavoz activo · Esperando mensajes y llamadas"
                    }
                    if (summary != lastNotificationSummary) {
                        promoteToForeground(summary)
                    }
                }

                delay(WATCHDOG_INTERVAL_MS)
            }
        }
    }

    private fun ensureTelephonyListenerRegistered() {
        if (telephonyListenerRegistered) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_PHONE_STATE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        mainHandler.post {
            if (telephonyListenerRegistered) return@post
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = Api31CallStateCallback { state -> handleTelephonyCallState(state) }
                val registered = runCatching {
                    tm.registerTelephonyCallback(mainExecutor, cb)
                    telephonyCallback = cb
                    telephonyListenerRegistered = true
                }.isSuccess
                if (!registered) telephonyCallback = null
            } else {
                registerLegacyPhoneStateListener(tm)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyPhoneStateListener(tm: TelephonyManager) {
        val listener = object : android.telephony.PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                handleTelephonyCallState(state)
            }
        }
        val registered = runCatching {
            tm.listen(listener, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
            telephonyCallback = listener
            telephonyListenerRegistered = true
        }.isSuccess
        if (!registered) telephonyCallback = null
    }

    private fun unregisterTelephonyListener() {
        val cb = telephonyCallback ?: return
        telephonyCallback = null
        telephonyListenerRegistered = false
        mainHandler.post {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    (cb as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
                }
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                    (cb as? android.telephony.PhoneStateListener)?.let {
                        tm.listen(it, android.telephony.PhoneStateListener.LISTEN_NONE)
                    }
                }
            }
        }
    }

    private fun handleTelephonyCallState(state: Int) {
        currentTelephonyCallState = state
        val app = application as? OidoBtApplication ?: return
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                ringingFallbackJob?.cancel()
                val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
                val wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "OidoBT::TelephonyCallFallbackWakeLock",
                ).apply {
                    setReferenceCounted(false)
                    acquire(20_000L)
                }
                ringingFallbackJob = serviceScope.launch {
                    try {
                        delay(450L)
                        if (currentTelephonyCallState != TelephonyManager.CALL_STATE_RINGING) {
                            return@launch
                        }
                        if (app.container.playbackManager.hasActiveCall()) {
                            return@launch
                        }
                        val now = System.currentTimeMillis()
                        val fromNotification = WhatsAppAudioListenerService.findActiveIncomingCallFallback()
                        val parsedCall: ParsedWhatsAppMessage.IncomingCall
                        val callKey: String
                        if (fromNotification != null) {
                            callKey = fromNotification.first
                            parsedCall = fromNotification.second
                        } else {
                            parsedCall = WhatsAppNotificationParser.parseRawCall(
                                packageName = "com.android.server.telecom",
                                rawCaller = "Llamada entrante",
                                rawBody = "Llamada entrante",
                                postTime = now,
                                allowAmbiguousCallingText = true,
                            ) ?: return@launch
                            callKey = "${AudioPlaybackManager.TELEPHONY_CALL_KEY_PREFIX}${now / 15_000L}"
                        }
                        app.container.messageProcessor.process(
                            parsed = parsedCall,
                            sbnKey = callKey,
                            arrivedAtMs = now,
                            allowPendingQueue = false,
                            sbnPostTimeMs = now,
                        )
                    } finally {
                        if (wakeLock.isHeld) {
                            wakeLock.release()
                        }
                    }
                }
            }

            TelephonyManager.CALL_STATE_OFFHOOK,
            TelephonyManager.CALL_STATE_IDLE -> {
                ringingFallbackJob?.cancel()
                ringingFallbackJob = null
                app.container.playbackManager.stopNonWhatsAppCallAnnouncements("Estado telefónico $state")
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31CallStateCallback(
        private val onState: (Int) -> Unit,
    ) : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            onState(state)
        }
    }

    private fun promoteToForeground(summary: String) {
        lastNotificationSummary = summary
        val notification = buildNotification(summary)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        }
    }

    private fun buildNotification(summary: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("OídoBT activo")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Servicio activo OídoBT",
                    NotificationManager.IMPORTANCE_MIN,
                ).apply {
                    description = "Mantiene OídoBT escuchando mensajes y llamadas en segundo plano."
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "oidobt_keep_alive_min"
        private const val NOTIFICATION_ID = 4107
        private const val RESTART_REQUEST_CODE = 4108
        private const val WATCHDOG_INTERVAL_MS = 20_000L

        const val ACTION_START = "com.example.action.START_KEEP_ALIVE"
        const val ACTION_STOP = "com.example.action.STOP_KEEP_ALIVE"
        const val ACTION_RESTART_KEEP_ALIVE = "com.example.action.RESTART_KEEP_ALIVE"

        @Volatile
        private var currentTelephonyCallState = TelephonyManager.CALL_STATE_IDLE

        fun isTelephonyRinging(): Boolean = currentTelephonyCallState == TelephonyManager.CALL_STATE_RINGING

        fun sync(context: Context, serviceEnabled: Boolean) {
            if (serviceEnabled) {
                val intent = Intent(context, OidoBtKeepAliveService::class.java).apply {
                    action = ACTION_START
                }
                runCatching {
                    ContextCompat.startForegroundService(context, intent)
                }
            } else {
                val intent = Intent(context, OidoBtKeepAliveService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching {
                    context.stopService(Intent(context, OidoBtKeepAliveService::class.java))
                }
                runCatching {
                    context.startService(intent)
                }
            }
        }
    }
}
