package com.example.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.view.KeyEvent
import com.example.MainActivity
import com.example.OidoBtApplication
import com.example.R

class DocumentReaderService : Service() {

    private var mediaSession: MediaSession? = null
    private lateinit var controller: DocumentReaderController

    override fun onCreate() {
        super.onCreate()
        val app = application as OidoBtApplication
        controller = app.container.documentReaderController
        createNotificationChannel()
        initMediaSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_STOP_SERVICE -> {
                stopForegroundCompat()
                mediaSession?.isActive = false
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = controller.state.value
        if (!state.isPlaying && !state.isPaused && intent?.action == ACTION_SYNC) {
            stopForegroundCompat()
            mediaSession?.isActive = false
            stopSelf()
            return START_NOT_STICKY
        }

        updateMediaSession(state)
        val notification = buildMediaNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "androidDocumentReader")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                controller.playOrResume()
            }

            override fun onPause() {
                controller.pause()
            }

            override fun onStop() {
                controller.stop()
            }

            override fun onSkipToNext() {
                controller.skipNext()
            }

            override fun onSkipToPrevious() {
                controller.skipPrevious()
            }

            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (keyEvent?.action == KeyEvent.ACTION_DOWN) {
                    when (keyEvent.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_HEADSETHOOK,
                        -> {
                            controller.togglePlayPause()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            controller.pause()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            controller.playOrResume()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            controller.skipNext()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            controller.skipPrevious()
                            return true
                        }
                    }
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun updateMediaSession(state: DocumentReaderState) {
        val session = mediaSession ?: return
        session.isActive = true

        val pbState = when {
            state.isPlaying -> PlaybackState.STATE_PLAYING
            state.isPaused -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP

        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, state.currentChunkIndex.toLong(), state.speechRate)
                .build(),
        )

        val subtitle = if (state.chunks.isNotEmpty()) {
            "Fragmento ${state.currentChunkIndex + 1} de ${state.chunks.size}"
        } else {
            "Lector de estudio"
        }

        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .build(),
        )
    }

    private fun buildMediaNotification(state: DocumentReaderState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevPending = serviceActionPendingIntent(1, ACTION_PREV)
        val togglePending = serviceActionPendingIntent(2, ACTION_TOGGLE_PLAY_PAUSE)
        val nextPending = serviceActionPendingIntent(3, ACTION_NEXT)
        val stopPending = serviceActionPendingIntent(4, ACTION_STOP_SERVICE)

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Anterior",
            prevPending,
        ).build()

        val toggleIcon = if (state.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val toggleLabel = if (state.isPlaying) "Pausar" else "Reproducir"
        val toggleAction = Notification.Action.Builder(
            Icon.createWithResource(this, toggleIcon),
            toggleLabel,
            togglePending,
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Siguiente",
            nextPending,
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Cerrar",
            stopPending,
        ).build()

        val statusLine = if (state.chunks.isNotEmpty()) {
            val statusWord = if (state.isPlaying) "Leyendo" else "En pausa"
            "$statusWord • Fragmento ${state.currentChunkIndex + 1} de ${state.chunks.size}"
        } else {
            "Lector de documentos"
        }

        val style = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { style.setMediaSession(it) }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setContentTitle("android")
            .setContentText("")
            .setContentIntent(openPending)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(toggleAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(style)
            .build()
    }

    private fun serviceActionPendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, DocumentReaderService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lector de documentos",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controla la lectura de PDF, Word y texto desde tus audífonos Bluetooth."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "android_document_reader"
        const val NOTIFICATION_ID = 8201

        const val ACTION_START_OR_SYNC = "com.example.reader.ACTION_START_OR_SYNC"
        const val ACTION_SYNC = "com.example.reader.ACTION_SYNC"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.reader.ACTION_TOGGLE_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.reader.ACTION_NEXT"
        const val ACTION_PREV = "com.example.reader.ACTION_PREV"
        const val ACTION_STOP_SERVICE = "com.example.reader.ACTION_STOP_SERVICE"
    }
}
