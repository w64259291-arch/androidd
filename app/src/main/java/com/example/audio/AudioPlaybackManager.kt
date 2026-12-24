package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.OidoBtApplication
import com.example.data.ActivityLogStore
import com.example.data.EventOutcome
import com.example.data.MessageKind
import com.example.data.PlaybackStatus
import com.example.data.VoiceNoteSource
import com.example.email.SecureCredentialStore
import com.example.email.WhatabotForwarder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

sealed interface AudioTask {
    data class SpeakText(
        val sender: String,
        val spokenText: String,
        val speechRate: Float,
        val boostVolumeIfZero: Boolean = false,
        val notificationKey: String? = null,
        val enqueuedAtNanos: Long = System.nanoTime(),
        val stopOnWhatsAppOpen: Boolean = false,
    ) : AudioTask

    data class PlayVoiceNote(
        val sender: String,
        val introText: String?,
        val source: VoiceNoteSource,
        val speechRate: Float,
        val boostVolumeIfZero: Boolean = false,
        val notificationKey: String? = null,
        val enqueuedAtNanos: Long = System.nanoTime(),
        val stopOnWhatsAppOpen: Boolean = false,
    ) : AudioTask

    data class AnnounceCall(
        val callKey: String,
        val sender: String,
        val spokenText: String,
        val speechRate: Float,
        val isWhatsAppCall: Boolean = false,
        val routeLabel: String = "Audio directo",
        val boostVolumeIfZero: Boolean = false,
    ) : AudioTask
}

class AudioPlaybackManager(
    private val context: Context,
    private val activityLogStore: ActivityLogStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val queue = Channel<AudioTask>(capacity = Channel.UNLIMITED)

    private var tts: TextToSpeech? = null
    private var ttsReadyDeferred = CompletableDeferred<Boolean>()
    private val ttsInitState = java.util.concurrent.atomic.AtomicInteger(TTS_PENDING)
    private val utteranceCallbacks = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val callTokenGenerator = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var activeCallToken: Long = 0L
    @Volatile
    private var activeCallKey: String? = null
    @Volatile
    private var activeCallSpokenText: String? = null
    @Volatile
    private var activeCallIsWhatsApp: Boolean = false
    @Volatile
    private var activeCallCancelReason: String? = null
    private val cancelledCallKeys = LinkedHashSet<String>()
    private val cancelledMessageKeys = LinkedHashMap<String, Long>()
    private val messageTokenGenerator = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var activeMessageToken: Long = 0L
    @Volatile
    private var activeMessageKey: String? = null
    @Volatile
    private var activeMessageEnqueuedAtNanos: Long = 0L
    @Volatile
    private var activeMessageCancelledByRead: Boolean = false
    @Volatile
    private var allMessagesCancelledAtNanos: Long = 0L
    private var activeCallJob: Job? = null
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeMediaPlayerDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var stopRequested = false

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val alarmAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val ringtoneAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val voiceCommAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val callAccessibilityAttributes = AudioAttributes.Builder()
        .setUsage(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY
            } else {
                AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            },
        )
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var activeFocusRequest: AudioFocusRequest? = null
    private var activeCallFocusRequest: AudioFocusRequest? = null

    init {
        initTts()
        scope.launch {
            for (task in queue) {
                executeTask(task)
            }
        }
    }

    private fun initTts() {
        ttsInitState.set(TTS_PENDING)
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val preferredLocales = listOf(
                        Locale.getDefault().takeIf { it.language == "es" },
                        Locale("es", "MX"),
                        Locale("es", "ES"),
                        Locale("es", "US"),
                        Locale.getDefault(),
                    ).filterNotNull()

                    for (locale in preferredLocales) {
                        val res = engine.setLanguage(locale)
                        if (res != TextToSpeech.LANG_MISSING_DATA &&
                            res != TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            break
                        }
                    }
                    engine.setAudioAttributes(mediaAttributes)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.complete(true)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.complete(false)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.complete(false)
                            }
                        }
                    })
                }
                ttsInitState.set(TTS_READY)
                if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(true)
            } else {
                ttsInitState.set(TTS_FAILED)
                if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(false)
            }
        }
    }

    fun ensureTtsReady() {
        val needsReinit = tts == null || ttsInitState.get() == TTS_FAILED
        if (needsReinit) {
            scope.launch {
                val stillNeeds = tts == null || ttsInitState.get() == TTS_FAILED
                if (stillNeeds) {
                    runCatching { tts?.shutdown() }
                    ttsReadyDeferred = CompletableDeferred()
                    initTts()
                }
            }
        }
    }

    private suspend fun reinitTtsAndAwait(timeoutMs: Long): TextToSpeech? =
        withContext(Dispatchers.Main.immediate) {
            runCatching { tts?.shutdown() }
            tts = null
            ttsReadyDeferred = CompletableDeferred()
            initTts()
            val ready = withTimeoutOrNull(timeoutMs) { ttsReadyDeferred.await() } ?: false
            if (ready) tts else null
        }

    fun enqueueTextMessage(
        sender: String,
        spokenText: String,
        speechRate: Float,
        boostVolumeIfZero: Boolean = false,
        notificationKey: String? = null,
        stopOnWhatsAppOpen: Boolean = false,
    ) {
        ensureTtsReady()
        queue.trySend(
            AudioTask.SpeakText(
                sender = sender,
                spokenText = spokenText,
                speechRate = speechRate,
                boostVolumeIfZero = boostVolumeIfZero,
                notificationKey = notificationKey?.takeIf { it.isNotBlank() },
                enqueuedAtNanos = System.nanoTime(),
                stopOnWhatsAppOpen = stopOnWhatsAppOpen,
            ),
        )
    }

    fun enqueueVoiceNote(
        sender: String,
        introText: String?,
        source: VoiceNoteSource,
        speechRate: Float,
        boostVolumeIfZero: Boolean = false,
        notificationKey: String? = null,
        stopOnWhatsAppOpen: Boolean = false,
    ) {
        ensureTtsReady()
        queue.trySend(
            AudioTask.PlayVoiceNote(
                sender = sender,
                introText = introText,
                source = source,
                speechRate = speechRate,
                boostVolumeIfZero = boostVolumeIfZero,
                notificationKey = notificationKey?.takeIf { it.isNotBlank() },
                enqueuedAtNanos = System.nanoTime(),
                stopOnWhatsAppOpen = stopOnWhatsAppOpen,
            ),
        )
    }

    fun hasActiveCall(): Boolean = activeCallKey != null && activeCallJob?.isActive == true

    fun enqueueCallAnnouncement(
        callKey: String,
        sender: String,
        spokenText: String,
        speechRate: Float,
        isWhatsAppCall: Boolean = false,
        routeLabel: String = "Audio directo",
        boostVolumeIfZero: Boolean = false,
    ) {
        ensureTtsReady()
        synchronized(cancelledCallKeys) {
            cancelledCallKeys.remove(callKey)
        }
        val currentKey = activeCallKey
        if (currentKey != null && activeCallJob?.isActive == true) {
            if (currentKey == callKey && activeCallSpokenText == spokenText) {
                return
            }
            if (!isWhatsAppCall && !activeCallIsWhatsApp) {
                val currentText = activeCallSpokenText.orEmpty()
                val currentIsGeneric = currentText.contains("desconocido", ignoreCase = true) ||
                    currentText.equals("Llamada entrante", ignoreCase = true)
                val incomingIsGeneric = spokenText.contains("desconocido", ignoreCase = true) ||
                    spokenText.equals("Llamada entrante", ignoreCase = true)
                if (!currentIsGeneric && (incomingIsGeneric || currentText == spokenText)) {
                    return
                }
            }
        }
        activeCallCancelReason = "Reemplazada por otro aviso"
        activeCallJob?.cancel()
        stopCurrentPlayback()
        abandonCallAudioFocus()
        stopRequested = false
        val newToken = callTokenGenerator.incrementAndGet()
        activeCallToken = newToken
        activeCallKey = callKey
        activeCallSpokenText = spokenText
        activeCallIsWhatsApp = isWhatsAppCall
        activeCallCancelReason = null
        activeCallJob = scope.launch {
            executeCallAnnouncement(
                task = AudioTask.AnnounceCall(
                    callKey = callKey,
                    sender = sender,
                    spokenText = spokenText,
                    speechRate = speechRate,
                    isWhatsAppCall = isWhatsAppCall,
                    routeLabel = routeLabel,
                    boostVolumeIfZero = boostVolumeIfZero,
                ),
                token = newToken,
            )
        }
    }

    fun stopCallAnnouncement(callKey: String, reason: String = "Notificación cerrada") {
        if (callKey.isBlank()) return
        synchronized(cancelledCallKeys) {
            cancelledCallKeys.add(callKey)
            if (cancelledCallKeys.size > 40) {
                val oldest = cancelledCallKeys.firstOrNull()
                if (oldest != null) cancelledCallKeys.remove(oldest)
            }
        }
        if (activeCallKey == callKey) {
            activeCallCancelReason = reason
            activeCallKey = null
            activeCallSpokenText = null
            activeCallIsWhatsApp = false
            activeCallJob?.cancel()
            activeCallJob = null
            stopCurrentPlayback()
            abandonCallAudioFocus()
        }
    }

    fun stopCallScreeningAnnouncements(reason: String = "Llamada finalizada") {
        val current = activeCallKey ?: return
        if (current.startsWith(com.example.service.OidoBtCallScreeningService.CALL_KEY_PREFIX) ||
            current.startsWith(TELEPHONY_CALL_KEY_PREFIX)
        ) {
            stopCallAnnouncement(current, reason)
        }
    }

    fun stopNonWhatsAppCallAnnouncements(reason: String = "Llamada finalizada") {
        val current = activeCallKey ?: return
        if (!activeCallIsWhatsApp) {
            stopCallAnnouncement(current, reason)
        }
    }

    fun stopCurrentPlayback() {
        stopRequested = true
        tts?.stop()
        utteranceCallbacks.values.forEach { it.complete(false) }
        utteranceCallbacks.clear()
        val mpDeferred = activeMediaPlayerDeferred
        activeMediaPlayerDeferred = null
        mpDeferred?.complete(false)
        val mp = activeMediaPlayer
        activeMediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
        activityLogStore.setPlaybackStatus(PlaybackStatus.Idle)
    }

    fun cancelMessageForNotificationKey(notificationKey: String, reason: String = "Chat abierto") {
        if (notificationKey.isBlank()) return
        val cancelledAtNanos = System.nanoTime()
        synchronized(cancelledMessageKeys) {
            cancelledMessageKeys[notificationKey] = cancelledAtNanos
            if (cancelledMessageKeys.size > 60) {
                val oldestKey = cancelledMessageKeys.entries.firstOrNull()?.key
                if (oldestKey != null) cancelledMessageKeys.remove(oldestKey)
            }
        }
        val matchesActive = MessageReadStopPolicy.shouldCancelTask(
            taskNotificationKey = activeMessageKey,
            taskEnqueuedAtNanos = activeMessageEnqueuedAtNanos,
            removedNotificationKey = notificationKey,
            cancelledAtNanos = cancelledAtNanos,
        )
        if (matchesActive && activeCallKey == null) {
            activeMessageCancelledByRead = true
            stopCurrentPlayback()
            android.util.Log.d("android", "Playback stopped for read notification: $reason")
        }
    }

    fun cancelAllActiveMessages() {
        val cancelledAtNanos = System.nanoTime()
        allMessagesCancelledAtNanos = cancelledAtNanos
        if (!activeMessageKey.isNullOrBlank() &&
            activeMessageEnqueuedAtNanos <= cancelledAtNanos &&
            activeCallKey == null
        ) {
            activeMessageCancelledByRead = true
            stopCurrentPlayback()
        }
    }

    fun wasMessageCancelledSince(notificationKey: String?, enqueuedAtNanos: Long): Boolean {
        if (!notificationKey.isNullOrBlank()) {
            val allCancelledAt = allMessagesCancelledAtNanos
            if (allCancelledAt > 0L && enqueuedAtNanos <= allCancelledAt) {
                return true
            }
            val keyCancelledAt = synchronized(cancelledMessageKeys) {
                cancelledMessageKeys[notificationKey]
            } ?: return false
            return MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = notificationKey,
                taskEnqueuedAtNanos = enqueuedAtNanos,
                removedNotificationKey = notificationKey,
                cancelledAtNanos = keyCancelledAt,
            )
        }
        return false
    }

    fun isWhatsAppCurrentlyInForeground(): Boolean {
        return WhatsAppForegroundMonitor.isWhatsAppCurrentlyInForeground(context)
    }

    suspend fun synthesizeSampleAudioFile(text: String): java.io.File? {
        val ready = withTimeoutOrNull(5000L) { ttsReadyDeferred.await() } ?: false
        val engine = tts ?: return null
        if (!ready) return null

        val outFile = java.io.File(context.cacheDir, "android_sample_${System.currentTimeMillis()}.wav")
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCallbacks[utteranceId] = deferred

        val res = engine.synthesizeToFile(text, null, outFile, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            utteranceCallbacks.remove(utteranceId)
            return null
        }
        withTimeoutOrNull(15_000L) { deferred.await() }
        utteranceCallbacks.remove(utteranceId)
        return outFile.takeIf { it.exists() && it.length() > 0L }
    }

    private suspend fun executeTask(task: AudioTask) {
        if (task is AudioTask.SpeakText && wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) {
            return
        }
        if (task is AudioTask.PlayVoiceNote && wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) {
            return
        }
        if (task !is AudioTask.AnnounceCall && activeCallKey != null) {
            while (activeCallKey != null) {
                delay(250L)
            }
        }
        if (task is AudioTask.SpeakText && wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) {
            return
        }
        if (task is AudioTask.PlayVoiceNote && wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) {
            return
        }
        stopRequested = false
        val messageToken = if (task !is AudioTask.AnnounceCall) {
            val token = messageTokenGenerator.incrementAndGet()
            activeMessageToken = token
            activeMessageKey = when (task) {
                is AudioTask.SpeakText -> task.notificationKey
                is AudioTask.PlayVoiceNote -> task.notificationKey
                is AudioTask.AnnounceCall -> null
            }
            activeMessageEnqueuedAtNanos = when (task) {
                is AudioTask.SpeakText -> task.enqueuedAtNanos
                is AudioTask.PlayVoiceNote -> task.enqueuedAtNanos
                is AudioTask.AnnounceCall -> 0L
            }
            activeMessageCancelledByRead = false
            token
        } else {
            0L
        }
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "android::AudioPlaybackWakeLock",
        )
        wakeLock.setReferenceCounted(false)
        wakeLock.acquire(2 * 60 * 1000L)

        val shouldBoostVolume = when (task) {
            is AudioTask.SpeakText -> task.boostVolumeIfZero
            is AudioTask.PlayVoiceNote -> task.boostVolumeIfZero
            is AudioTask.AnnounceCall -> task.boostVolumeIfZero
        }
        if (shouldBoostVolume) {
            ensureMediaVolumeAudibleIfZero()
        }

        val wasMusicPlaying = audioManager.isMusicActive
        requestAudioFocus()
        if (wasMusicPlaying) {
            delay(150L)
        }
        val shouldWatchWhatsAppOpen = when (task) {
            is AudioTask.SpeakText -> task.stopOnWhatsAppOpen
            is AudioTask.PlayVoiceNote -> task.stopOnWhatsAppOpen
            is AudioTask.AnnounceCall -> false
        }
        val usageGranted = shouldWatchWhatsAppOpen && WhatsAppForegroundMonitor.hasUsageStatsAccess(context)
        if (usageGranted && WhatsAppForegroundMonitor.isWhatsAppCurrentlyInForeground(context)) {
            val (sender, preview, kind) = when (task) {
                is AudioTask.SpeakText -> Triple(task.sender, task.spokenText, MessageKind.TEXT)
                is AudioTask.PlayVoiceNote -> Triple(task.sender, task.introText ?: "Nota de voz", MessageKind.VOICE_NOTE)
                is AudioTask.AnnounceCall -> Triple(task.sender, task.spokenText, MessageKind.CALL)
            }
            activityLogStore.addEvent(
                sender = sender,
                preview = preview,
                kind = kind,
                outcome = EventOutcome.SKIPPED_DISABLED,
                detail = "WhatsApp abierto en pantalla",
            )
            if (activeCallKey == null) {
                abandonAudioFocus()
                activityLogStore.setPlaybackStatus(PlaybackStatus.Idle)
            }
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
            return
        }
        val whatsAppOpenMonitorJob = if (usageGranted) {
            scope.launch(Dispatchers.IO) {
                while (isActive && activeMessageToken == messageToken && activeCallKey == null) {
                    if (WhatsAppForegroundMonitor.isWhatsAppCurrentlyInForeground(context)) {
                        cancelAllActiveMessages()
                        val (sender, preview, kind) = when (task) {
                            is AudioTask.SpeakText -> Triple(task.sender, task.spokenText, MessageKind.TEXT)
                            is AudioTask.PlayVoiceNote -> Triple(task.sender, task.introText ?: "Nota de voz", MessageKind.VOICE_NOTE)
                            is AudioTask.AnnounceCall -> Triple(task.sender, task.spokenText, MessageKind.CALL)
                        }
                        activityLogStore.addEvent(
                            sender = sender,
                            preview = preview,
                            kind = kind,
                            outcome = EventOutcome.SKIPPED_DISABLED,
                            detail = "Detenido: abriste WhatsApp",
                        )
                        break
                    }
                    delay(250L)
                }
            }
        } else {
            null
        }
        try {
            when (task) {
                is AudioTask.SpeakText -> {
                    if (wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) return
                    activityLogStore.setPlaybackStatus(
                        PlaybackStatus.Speaking(task.sender, task.spokenText),
                    )
                    speakBlocking(task.spokenText, task.speechRate)
                }

                is AudioTask.PlayVoiceNote -> {
                    if (wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) return
                    if (!task.introText.isNullOrBlank()) {
                        activityLogStore.setPlaybackStatus(
                            PlaybackStatus.Speaking(task.sender, task.introText),
                        )
                        speakBlocking(task.introText, task.speechRate)
                    }
                    if (stopRequested || wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)) {
                        return
                    }
                    val displayName = when (val src = task.source) {
                        is VoiceNoteSource.FileSource -> src.file.name
                        is VoiceNoteSource.UriSource -> src.displayName
                    }
                    activityLogStore.setPlaybackStatus(
                        PlaybackStatus.PlayingVoiceNote(task.sender, displayName),
                    )
                    val played = playOpusBlocking(
                        source = task.source,
                        gainMillibels = if (task.boostVolumeIfZero) VOICE_NOTE_LOUDNESS_GAIN_MB else 0,
                    )
                    val stoppedIntentionally = stopRequested ||
                        activeMessageCancelledByRead ||
                        wasMessageCancelledSince(task.notificationKey, task.enqueuedAtNanos)
                    if (!played && !stoppedIntentionally) {
                        activityLogStore.addEvent(
                            sender = task.sender,
                            preview = displayName,
                            kind = MessageKind.VOICE_NOTE,
                            outcome = EventOutcome.ERROR,
                            detail = "No se pudo abrir el audio .opus",
                        )
                    }

                   
                }

                is AudioTask.AnnounceCall -> {
                    val token = callTokenGenerator.incrementAndGet()
                    activeCallToken = token
                    activeCallKey = task.callKey
                    activeCallSpokenText = task.spokenText
                    activeCallIsWhatsApp = task.isWhatsAppCall
                    activeCallCancelReason = null
                    executeCallAnnouncement(task, token)
                }
            }
        } finally {
            whatsAppOpenMonitorJob?.cancel()
            if (messageToken != 0L && activeMessageToken == messageToken) {
                activeMessageKey = null
                activeMessageEnqueuedAtNanos = 0L
                activeMessageCancelledByRead = false
            }
            if (activeCallKey == null) {
                abandonAudioFocus()
                activityLogStore.setPlaybackStatus(PlaybackStatus.Idle)
            }
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    private suspend fun speakBlocking(text: String, speechRate: Float) {
        if (stopRequested) return
        val ready = withTimeoutOrNull(5000L) { ttsReadyDeferred.await() } ?: false
        val engine = if (ready && tts != null) tts else reinitTtsAndAwait(4000L)
        if (engine == null || stopRequested) return

        val clampedRate = speechRate.coerceIn(0.6f, 1.8f)
        engine.setSpeechRate(clampedRate)

        val tempWav = java.io.File(context.cacheDir, "android_tts_${System.currentTimeMillis()}.wav")
        try {
            val uttId = UUID.randomUUID().toString()
            val synthDeferred = CompletableDeferred<Boolean>()
            utteranceCallbacks[uttId] = synthDeferred
            val synthParams = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val synthRes = engine.synthesizeToFile(text, synthParams, tempWav, uttId)
            if (synthRes == TextToSpeech.SUCCESS) {
                withTimeoutOrNull(6_000L) { synthDeferred.await() }
            }
            utteranceCallbacks.remove(uttId)

            if (!stopRequested && tempWav.exists() && tempWav.length() > 44L) {
                boostPcm16WavInPlace(tempWav, gainFactor = 2.6f)
                val played = playOpusBlocking(
                    source = VoiceNoteSource.FileSource(tempWav),
                    gainMillibels = TTS_LOUDNESS_GAIN_MB,
                    attributes = mediaAttributes,
                )
                if (played) return
            }
        } catch (_: Exception) {
            // Fall back to direct TTS below
        } finally {
            runCatching { tempWav.delete() }
        }

        if (stopRequested) return
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCallbacks[utteranceId] = deferred

        engine.setAudioAttributes(mediaAttributes)
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = engine.speak(text, TextToSpeech.QUEUE_ADD, params, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            utteranceCallbacks.remove(utteranceId)
            return
        }
        withTimeoutOrNull(45_000L) {
            deferred.await()
        }
        utteranceCallbacks.remove(utteranceId)
    }

    private fun isCallStillActive(
        callKey: String,
        token: Long,
        callEndedStably: Boolean,
    ): Boolean {
        if (stopRequested || activeCallKey != callKey || activeCallToken != token) return false
        val wasCancelled = synchronized(cancelledCallKeys) { cancelledCallKeys.contains(callKey) }
        if (wasCancelled) return false
        if (callEndedStably) return false
        return true
    }

    private fun isStreamMutedCompat(stream: Int): Boolean {
        return runCatching { audioManager.isStreamMute(stream) }.getOrDefault(false)
    }

    private fun ensureMediaVolumeAudibleIfZero() {
        runCatching {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVol <= 0) return@runCatching
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (isStreamMutedCompat(AudioManager.STREAM_MUSIC)) {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_UNMUTE,
                    0,
                )
            }
            val refreshedVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (currentVol == 0 || refreshedVol == 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
            }
        }
    }

    private fun isBluetoothScoActive(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val commType = runCatching { audioManager.communicationDevice?.type }.getOrNull()
            if (commType == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                return true
            }
        }
        @Suppress("DEPRECATION")
        return runCatching { audioManager.isBluetoothScoOn }.getOrDefault(false)
    }

    private fun streamLabel(stream: Int): String = when (stream) {
        AudioManager.STREAM_MUSIC -> "MUSIC"
        AudioManager.STREAM_VOICE_CALL -> "VOZ_LLAMADA"
        AudioManager.STREAM_ALARM -> "ALARMA"
        AudioManager.STREAM_RING -> "TIMBRE"
        AudioManager.STREAM_ACCESSIBILITY -> "ACCESIBILIDAD"
        else -> "STREAM_$stream"
    }

    private suspend fun executeCallAnnouncement(
        task: AudioTask.AnnounceCall,
        token: Long,
    ) {
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "android::CallAnnounceWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(60_000L)
        }

        val scoActive = isBluetoothScoActive()
        if (task.boostVolumeIfZero && !scoActive) {
            ensureMediaVolumeAudibleIfZero()
        }
        val musicVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val musicMuted = isStreamMutedCompat(AudioManager.STREAM_MUSIC)
        val alarmVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        val alarmMuted = isStreamMutedCompat(AudioManager.STREAM_ALARM)
        val ringVol = audioManager.getStreamVolume(AudioManager.STREAM_RING)
        val (callAttrs, callStream) = when {
            scoActive ->
                voiceCommAttributes to AudioManager.STREAM_VOICE_CALL
            musicVol > 0 && !musicMuted ->
                mediaAttributes to AudioManager.STREAM_MUSIC
            alarmVol > 0 && !alarmMuted ->
                alarmAttributes to AudioManager.STREAM_ALARM
            ringVol > 0 ->
                ringtoneAttributes to AudioManager.STREAM_RING
            else ->
                mediaAttributes to AudioManager.STREAM_MUSIC
        }

        val startedAtMs = SystemClock.elapsedRealtime()
        val sawRingtoneMode = java.util.concurrent.atomic.AtomicBoolean(
            audioManager.mode == AudioManager.MODE_RINGTONE,
        )
        val callEndedStably = java.util.concurrent.atomic.AtomicBoolean(false)
        val ringMonitorJob = scope.launch {
            var nonRingtoneStreak = 0
            var inCallStreak = 0
            while (isActive) {
                val telephonyConfirmedRinging = !task.isWhatsAppCall &&
                    com.example.service.OidoBtKeepAliveService.isTelephonyRinging()
                val mode = audioManager.mode
                val elapsed = SystemClock.elapsedRealtime() - startedAtMs
                if (mode == AudioManager.MODE_RINGTONE || telephonyConfirmedRinging) {
                    if (mode == AudioManager.MODE_RINGTONE) sawRingtoneMode.set(true)
                    nonRingtoneStreak = 0
                    inCallStreak = 0
                } else if (elapsed >= 1_500L && mode == AudioManager.MODE_IN_CALL) {
                    inCallStreak++
                    if (inCallStreak >= 3) {
                        activeCallCancelReason = "Modo teléfono en llamada"
                        callEndedStably.set(true)
                    }
                } else if (elapsed >= 1_500L &&
                    sawRingtoneMode.get() &&
                    mode == AudioManager.MODE_NORMAL
                ) {
                    inCallStreak = 0
                    nonRingtoneStreak++
                    if (nonRingtoneStreak >= 8) {
                        activeCallCancelReason = "Timbre terminado"
                        callEndedStably.set(true)
                    }
                } else {
                    nonRingtoneStreak = 0
                    inCallStreak = 0
                }

                if (!isCallStillActive(task.callKey, token, callEndedStably.get())) {
                    stopCurrentPlayback()
                    break
                }
                delay(120L)
            }
        }

        val tempWav = java.io.File(
            context.cacheDir,
            "android_call_${System.currentTimeMillis()}_${UUID.randomUUID()}.wav",
        )
        var playedAudio = false
        var diagnosticFailure: String? = null
        requestCallAudioFocus(callAttrs, callStream)
        try {
            if (!isCallStillActive(task.callKey, token, callEndedStably.get())) {
                diagnosticFailure = activeCallCancelReason ?: "Cancelada antes de iniciar"
                return
            }
            activityLogStore.setPlaybackStatus(
                PlaybackStatus.Speaking(task.sender, task.spokenText),
            )
            val ready = withTimeoutOrNull(3500L) { ttsReadyDeferred.await() } ?: false
            var engine = if (ready && tts != null) tts else reinitTtsAndAwait(4000L)
            if (engine == null) {
                diagnosticFailure = "Motor TTS no disponible"
                return
            }
            if (!isCallStillActive(task.callKey, token, callEndedStably.get())) {
                diagnosticFailure = activeCallCancelReason ?: "Cancelada al preparar voz"
                return
            }

            engine.setSpeechRate(task.speechRate.coerceIn(0.75f, 1.6f))
            val uttId = UUID.randomUUID().toString()
            val synthDeferred = CompletableDeferred<Boolean>()
            utteranceCallbacks[uttId] = synthDeferred
            val synthParams = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            var synthRes = engine.synthesizeToFile(task.spokenText, synthParams, tempWav, uttId)
            var synthOk = false
            if (synthRes == TextToSpeech.SUCCESS) {
                synthOk = withTimeoutOrNull(2_800L) { synthDeferred.await() } ?: false
            }
            utteranceCallbacks.remove(uttId)

            if ((!synthOk || !tempWav.exists() || tempWav.length() <= 44L) &&
                synthRes != TextToSpeech.SUCCESS &&
                isCallStillActive(task.callKey, token, callEndedStably.get())
            ) {
                engine = reinitTtsAndAwait(3500L) ?: engine
                engine.setSpeechRate(task.speechRate.coerceIn(0.75f, 1.6f))
                val retryId = UUID.randomUUID().toString()
                val retryDef = CompletableDeferred<Boolean>()
                utteranceCallbacks[retryId] = retryDef
                synthRes = engine.synthesizeToFile(task.spokenText, synthParams, tempWav, retryId)
                if (synthRes == TextToSpeech.SUCCESS) {
                    synthOk = withTimeoutOrNull(2_800L) { retryDef.await() } ?: false
                }
                utteranceCallbacks.remove(retryId)
            }

            val hasWav = tempWav.exists() && tempWav.length() > 44L
            if (hasWav) {
                boostPcm16WavInPlace(tempWav, gainFactor = 2.8f)
            }
            repeat(2) { iteration ->
                if (!isCallStillActive(task.callKey, token, callEndedStably.get())) return@repeat
                val gainMb = if (callStream == AudioManager.STREAM_MUSIC) {
                    CALL_LOUDNESS_GAIN_MB
                } else {
                    0
                }
                var iterPlayed = false
                if (hasWav) {
                    iterPlayed = playOpusBlocking(
                        source = VoiceNoteSource.FileSource(tempWav),
                        gainMillibels = gainMb,
                        attributes = callAttrs,
                    )
                }
                if (!iterPlayed && isCallStillActive(task.callKey, token, callEndedStably.get())) {
                    iterPlayed = speakCallDirect(engine, task.spokenText, callAttrs, callStream)
                }
                if (iterPlayed) {
                    playedAudio = true
                } else if (diagnosticFailure == null) {
                    diagnosticFailure = "Audio no pudo sonar (${streamLabel(callStream)}, wav=$hasWav)"
                }

                if (iteration == 0) {
                    var waitedMs = 0L
                    while (waitedMs < 1_000L) {
                        if (!isCallStillActive(task.callKey, token, callEndedStably.get())) break
                        delay(150L)
                        waitedMs += 150L
                    }
                }
            }
        } finally {
            ringMonitorJob.cancel()
            runCatching { tempWav.delete() }
            if (activeCallToken == token) {
                val vol = audioManager.getStreamVolume(callStream)
                val maxVol = audioManager.getStreamMaxVolume(callStream)
                val cancelReason = activeCallCancelReason
                if (playedAudio) {
                    activityLogStore.addEvent(
                        sender = task.sender,
                        preview = task.spokenText,
                        kind = MessageKind.CALL,
                        outcome = EventOutcome.READ_TTS,
                        detail = "${task.routeLabel} · ${streamLabel(callStream)} ($vol/$maxVol)",
                    )
                } else if (cancelReason != "Reemplazada por otro aviso") {
                    val reasonText = diagnosticFailure ?: cancelReason ?: "Audio de llamada cancelado"
                    activityLogStore.addEvent(
                        sender = task.sender,
                        preview = task.spokenText,
                        kind = MessageKind.CALL,
                        outcome = EventOutcome.ERROR,
                        detail = reasonText,
                    )
                }
                tts?.setAudioAttributes(mediaAttributes)
                abandonCallAudioFocus()
                if (activeCallKey == task.callKey) {
                    activeCallKey = null
                    activeCallSpokenText = null
                    activeCallIsWhatsApp = false
                }
                activityLogStore.setPlaybackStatus(PlaybackStatus.Idle)
            }
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    private suspend fun speakCallDirect(
        engine: TextToSpeech,
        text: String,
        callAttrs: AudioAttributes,
        callStream: Int,
    ): Boolean {
        if (stopRequested) return false
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCallbacks[utteranceId] = deferred
        engine.setAudioAttributes(callAttrs)
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, callStream)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            utteranceCallbacks.remove(utteranceId)
            return false
        }
        val done = withTimeoutOrNull(12_000L) { deferred.await() } ?: false
        utteranceCallbacks.remove(utteranceId)
        return done
    }

    private suspend fun playOpusBlocking(
        source: VoiceNoteSource,
        gainMillibels: Int = 0,
        attributes: AudioAttributes = mediaAttributes,
    ): Boolean = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            if (stopRequested || !isActive) return@withContext false
            if (attempt > 0) {
                delay(450L)
            }
            val player = MediaPlayer()
            var enhancer: LoudnessEnhancer? = null
            activeMediaPlayer = player
            try {
                player.setAudioAttributes(attributes)
                player.setVolume(1.0f, 1.0f)
                when (source) {
                    is VoiceNoteSource.FileSource -> {
                        if (!source.file.exists() || source.file.length() <= 0L) {
                            throw IllegalStateException("Voice note file missing or empty")
                        }
                        try {
                            FileInputStream(source.file).use { fis ->
                                player.setDataSource(fis.fd)
                            }
                        } catch (_: Exception) {
                            player.setDataSource(source.file.absolutePath)
                        }
                    }

                    is VoiceNoteSource.UriSource -> {
                        val uri = Uri.parse(source.uriString)
                        var configured = false
                        try {
                            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                                player.setDataSource(pfd.fileDescriptor)
                                configured = true
                            }
                        } catch (_: Exception) {
                            configured = false
                        }
                        if (!configured) {
                            player.setDataSource(context, uri)
                        }
                    }
                }
                player.prepare()
                if (gainMillibels > 0 && attempt == 0) {
                    enhancer = runCatching {
                        LoudnessEnhancer(player.audioSessionId).apply {
                            setTargetGain(gainMillibels)
                            enabled = true
                        }
                    }.getOrNull()
                }
                val playbackDeferred = CompletableDeferred<Boolean>()
                activeMediaPlayerDeferred = playbackDeferred
                player.setOnCompletionListener {
                    playbackDeferred.complete(true)
                }
                player.setOnErrorListener { _, _, _ ->
                    playbackDeferred.complete(false)
                    true
                }
                if (stopRequested || !isActive) {
                    playbackDeferred.complete(false)
                    return@withContext false
                }
                player.start()
                val playbackSucceeded = withTimeoutOrNull(180_000L) {
                    playbackDeferred.await()
                } ?: false
                if (playbackSucceeded) return@withContext true
            } catch (_: Exception) {
                // Retry once before reporting error
            } finally {
                activeMediaPlayerDeferred?.complete(false)
                if (activeMediaPlayer === player) {
                    activeMediaPlayer = null
                    activeMediaPlayerDeferred = null
                }
                runCatching { enhancer?.release() }
                runCatching { player.release() }
            }
        }
        false
    }

    private fun boostPcm16WavInPlace(wavFile: java.io.File, gainFactor: Float) {
        runCatching {
            val bytes = wavFile.readBytes()
            if (bytes.size < 44) return@runCatching
            if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte() ||
                bytes[8] != 'W'.code.toByte() || bytes[9] != 'A'.code.toByte() ||
                bytes[10] != 'V'.code.toByte() || bytes[11] != 'E'.code.toByte()
            ) {
                return@runCatching
            }

            var pos = 12
            var isPcm16 = false
            var dataStart = -1
            var dataSize = 0
            while (pos + 8 <= bytes.size) {
                val id0 = bytes[pos].toInt().toChar()
                val id1 = bytes[pos + 1].toInt().toChar()
                val id2 = bytes[pos + 2].toInt().toChar()
                val id3 = bytes[pos + 3].toInt().toChar()
                val chunkId = "$id0$id1$id2$id3"
                val chunkSize = ((bytes[pos + 4].toInt() and 0xFF)) or
                    ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 7].toInt() and 0xFF) shl 24)
                val chunkBody = pos + 8
                if (chunkSize < 0 || chunkBody > bytes.size) break
                if (chunkId == "fmt " && chunkSize >= 16 && chunkBody + 16 <= bytes.size) {
                    val audioFormat = (bytes[chunkBody].toInt() and 0xFF) or
                        ((bytes[chunkBody + 1].toInt() and 0xFF) shl 8)
                    val bitsPerSample = (bytes[chunkBody + 14].toInt() and 0xFF) or
                        ((bytes[chunkBody + 15].toInt() and 0xFF) shl 8)
                    isPcm16 = audioFormat == 1 && bitsPerSample == 16
                } else if (chunkId == "data") {
                    dataStart = chunkBody
                    dataSize = minOf(chunkSize, bytes.size - chunkBody)
                    break
                }
                val padded = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
                pos = chunkBody + padded
            }

            if (!isPcm16 || dataStart < 0 || dataSize < 2) return@runCatching

            var i = dataStart
            val end = dataStart + (dataSize and 1.inv())
            while (i + 1 < end) {
                val lo = bytes[i].toInt() and 0xFF
                val hi = bytes[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val boosted = (sample * gainFactor)
                val softLimited = when {
                    boosted > 24_000f -> 24_000f + (boosted - 24_000f) / (1f + (boosted - 24_000f) / 8_767f)
                    boosted < -24_000f -> -24_000f + (boosted + 24_000f) / (1f + (-boosted - 24_000f) / 8_767f)
                    else -> boosted
                }
                val outSample = softLimited.toInt().coerceIn(-32_767, 32_767)
                bytes[i] = (outSample and 0xFF).toByte()
                bytes[i + 1] = ((outSample shr 8) and 0xFF).toByte()
                i += 2
            }
            wavFile.writeBytes(bytes)
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(mediaAttributes)
                .setWillPauseWhenDucked(false)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener {}
                .build()
            activeFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            activeFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }

    private fun requestCallAudioFocus(callAttrs: AudioAttributes, callStream: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(callAttrs)
                .setOnAudioFocusChangeListener {}
                .build()
            activeCallFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                callStream,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    private fun abandonCallAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeCallFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            activeCallFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }

    companion object {
        const val TELEPHONY_CALL_KEY_PREFIX = "telephony_call_"
        private const val TTS_LOUDNESS_GAIN_MB = 1000
        private const val CALL_LOUDNESS_GAIN_MB = 1100
        private const val VOICE_NOTE_LOUDNESS_GAIN_MB = 1000
        private const val TTS_PENDING = 0
        private const val TTS_READY = 1
        private const val TTS_FAILED = 2
    }
}
