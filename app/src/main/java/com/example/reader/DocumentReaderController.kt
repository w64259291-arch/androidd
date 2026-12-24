package com.example.reader

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class DocumentReaderState(
    val title: String = "Documento de estudio",
    val rawText: String = "",
    val chunks: List<String> = emptyList(),
    val currentChunkIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val speechRate: Float = 1.0f,
    val isLoadingFile: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasContent: Boolean get() = chunks.isNotEmpty()
}

class DocumentReaderController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _state = MutableStateFlow(DocumentReaderState())
    val state: StateFlow<DocumentReaderState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsReadyDeferred = CompletableDeferred<Boolean>()
    private val utteranceCallbacks = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private var playbackJob: Job? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (_state.value.isPlaying) {
                    pause()
                }
            }
        }
    }

    init {
        initTts()
    }

    private fun initTts() {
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

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.complete(false)
                            }
                        }
                    })
                }
                if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(true)
            } else {
                if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(false)
            }
        }
    }

    fun loadFromUri(uri: Uri) {
        stop()
        _state.update { it.copy(isLoadingFile = true, errorMessage = null) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                DocumentTextExtractor.extractFromUri(context, uri)
            }
            when (result) {
                is DocumentExtractionResult.Success -> {
                    val chunks = DocumentTextExtractor.splitIntoReadableChunks(result.text)
                    _state.update {
                        it.copy(
                            title = result.title,
                            rawText = result.text,
                            chunks = chunks,
                            currentChunkIndex = 0,
                            isLoadingFile = false,
                            isPlaying = false,
                            isPaused = false,
                            errorMessage = null,
                        )
                    }
                }
                is DocumentExtractionResult.Error -> {
                    _state.update {
                        it.copy(
                            isLoadingFile = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    fun updateText(newText: String, customTitle: String? = null) {
        val wasPlaying = _state.value.isPlaying
        if (wasPlaying) {
            pause()
        }
        val chunks = DocumentTextExtractor.splitIntoReadableChunks(newText)
        _state.update { current ->
            val maxIdx = (chunks.size - 1).coerceAtLeast(0)
            current.copy(
                title = customTitle ?: current.title.ifBlank { "Texto de estudio" },
                rawText = newText,
                chunks = chunks,
                currentChunkIndex = if (chunks.isEmpty()) 0 else current.currentChunkIndex.coerceAtMost(maxIdx),
                isPaused = false,
                errorMessage = null,
            )
        }
    }

    fun clearDocument() {
        stop()
        _state.update {
            it.copy(
                title = "Documento de estudio",
                rawText = "",
                chunks = emptyList(),
                currentChunkIndex = 0,
                isPlaying = false,
                isPaused = false,
                errorMessage = null,
            )
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.7f, 1.8f)
        val wasPlaying = _state.value.isPlaying
        _state.update { it.copy(speechRate = clamped) }
        if (wasPlaying) {
            playFromIndex(_state.value.currentChunkIndex)
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun playOrResume() {
        val current = _state.value
        if (current.chunks.isEmpty()) {
            val rebuilt = DocumentTextExtractor.splitIntoReadableChunks(current.rawText)
            if (rebuilt.isEmpty()) {
                _state.update { it.copy(errorMessage = "Carga un PDF/Word o pega texto primero.") }
                return
            }
            _state.update { it.copy(chunks = rebuilt, currentChunkIndex = 0) }
        }
        if (_state.value.isPlaying) return
        val startIndex = _state.value.currentChunkIndex.coerceIn(0, _state.value.chunks.lastIndex)
        playFromIndex(startIndex)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) {
            pause()
        } else {
            playOrResume()
        }
    }

    fun pause() {
        if (!_state.value.isPlaying) return
        playbackJob?.cancel()
        playbackJob = null
        stopActiveMediaAndTts()
        abandonAudioFocus()
        releaseWakeLock()
        _state.update { it.copy(isPlaying = false, isPaused = it.chunks.isNotEmpty()) }
        notifyServiceState(DocumentReaderService.ACTION_SYNC)
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        stopActiveMediaAndTts()
        abandonAudioFocus()
        releaseWakeLock()
        _state.update { it.copy(isPlaying = false, isPaused = false, currentChunkIndex = 0) }
        val stopIntent = Intent(context, DocumentReaderService::class.java).apply {
            action = DocumentReaderService.ACTION_STOP_SERVICE
        }
        runCatching { context.startService(stopIntent) }
    }

    private fun stopActiveMediaAndTts() {
        tts?.stop()
        utteranceCallbacks.values.forEach { it.complete(false) }
        utteranceCallbacks.clear()
        val mp = activeMediaPlayer
        activeMediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
    }

    fun skipNext() {
        val current = _state.value
        if (current.chunks.isEmpty()) return
        val next = (current.currentChunkIndex + 1).coerceAtMost(current.chunks.lastIndex)
        if (current.isPlaying) {
            playFromIndex(next)
        } else {
            _state.update { it.copy(currentChunkIndex = next) }
            notifyServiceState(DocumentReaderService.ACTION_SYNC)
        }
    }

    fun skipPrevious() {
        val current = _state.value
        if (current.chunks.isEmpty()) return
        val prev = (current.currentChunkIndex - 1).coerceAtLeast(0)
        if (current.isPlaying) {
            playFromIndex(prev)
        } else {
            _state.update { it.copy(currentChunkIndex = prev) }
            notifyServiceState(DocumentReaderService.ACTION_SYNC)
        }
    }

    fun jumpToChunk(index: Int) {
        val current = _state.value
        if (current.chunks.isEmpty()) return
        val clamped = index.coerceIn(0, current.chunks.lastIndex)
        if (current.isPlaying) {
            playFromIndex(clamped)
        } else {
            _state.update { it.copy(currentChunkIndex = clamped) }
        }
    }

    private fun playFromIndex(startIndex: Int) {
        playbackJob?.cancel()
        stopActiveMediaAndTts()

        val chunks = _state.value.chunks
        if (chunks.isEmpty()) return
        val clampedStart = startIndex.coerceIn(0, chunks.lastIndex)

        _state.update {
            it.copy(
                currentChunkIndex = clampedStart,
                isPlaying = true,
                isPaused = false,
                errorMessage = null,
            )
        }

        ensureForegroundServiceRunning()

        playbackJob = scope.launch {
            acquireWakeLock()
            requestAudioFocus()
            try {
                val ready = withTimeoutOrNull(5000L) { ttsReadyDeferred.await() } ?: false
                if (!ready) {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isPaused = false,
                            errorMessage = "El motor de voz del teléfono no está disponible.",
                        )
                    }
                    return@launch
                }

                var idx = clampedStart
                while (idx < _state.value.chunks.size && _state.value.isPlaying) {
                    _state.update { it.copy(currentChunkIndex = idx) }
                    notifyServiceState(DocumentReaderService.ACTION_SYNC)

                    val chunk = _state.value.chunks[idx]
                    val completed = speakChunkBlocking(chunk, _state.value.speechRate)
                    if (!completed || !_state.value.isPlaying) {
                        break
                    }
                    idx++
                }

                if (idx >= _state.value.chunks.size && _state.value.isPlaying) {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isPaused = false,
                            currentChunkIndex = 0,
                        )
                    }
                    notifyServiceState(DocumentReaderService.ACTION_SYNC)
                }
            } finally {
                abandonAudioFocus()
                releaseWakeLock()
            }
        }
    }

    private suspend fun speakChunkBlocking(text: String, rate: Float): Boolean {
        val engine = tts ?: return false
        engine.setSpeechRate(rate.coerceIn(0.7f, 1.8f))

        val tempWav = File(context.cacheDir, "android_doc_${System.currentTimeMillis()}.wav")
        try {
            val synthId = UUID.randomUUID().toString()
            val synthDeferred = CompletableDeferred<Boolean>()
            utteranceCallbacks[synthId] = synthDeferred
            val synthParams = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val synthRes = engine.synthesizeToFile(text, synthParams, tempWav, synthId)
            val synthOk = if (synthRes == TextToSpeech.SUCCESS) {
                withTimeoutOrNull(12_000L) { synthDeferred.await() } ?: false
            } else {
                false
            }
            utteranceCallbacks.remove(synthId)

            if (synthOk && tempWav.exists() && tempWav.length() > 44L) {
                if (!_state.value.isPlaying) return false
                return playWavBoostedBlocking(tempWav, gainMillibels = 1000)
            }
        } catch (_: Exception) {
            // Fall back to direct TTS below
        } finally {
            runCatching { tempWav.delete() }
        }

        if (!_state.value.isPlaying) return false
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCallbacks[utteranceId] = deferred

        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            utteranceCallbacks.remove(utteranceId)
            return false
        }
        return withTimeoutOrNull(120_000L) { deferred.await() } ?: false
    }

    private suspend fun playWavBoostedBlocking(file: File, gainMillibels: Int): Boolean =
        withContext(Dispatchers.IO) {
            val player = MediaPlayer()
            var enhancer: LoudnessEnhancer? = null
            activeMediaPlayer = player
            try {
                player.setAudioAttributes(mediaAttributes)
                player.setVolume(1.0f, 1.0f)
                FileInputStream(file).use { fis ->
                    player.setDataSource(fis.fd)
                }
                player.prepare()
                if (gainMillibels > 0) {
                    enhancer = runCatching {
                        LoudnessEnhancer(player.audioSessionId).apply {
                            setTargetGain(gainMillibels)
                            enabled = true
                        }
                    }.getOrNull()
                }
                var finishedCleanly = false
                withTimeoutOrNull(120_000L) {
                    finishedCleanly = suspendCancellableCoroutine<Boolean> { cont ->
                        player.setOnCompletionListener {
                            if (cont.isActive) cont.resume(true)
                        }
                        player.setOnErrorListener { _, _, _ ->
                            if (cont.isActive) cont.resume(false)
                            true
                        }
                        cont.invokeOnCancellation {
                            runCatching {
                                if (player.isPlaying) player.stop()
                            }
                        }
                        player.start()
                    }
                }
                finishedCleanly
            } catch (_: Exception) {
                false
            } finally {
                if (activeMediaPlayer === player) {
                    activeMediaPlayer = null
                }
                runCatching { enhancer?.release() }
                runCatching { player.release() }
            }
        }

    private fun ensureForegroundServiceRunning() {
        val intent = Intent(context, DocumentReaderService::class.java).apply {
            action = DocumentReaderService.ACTION_START_OR_SYNC
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun notifyServiceState(action: String) {
        val intent = Intent(context, DocumentReaderService::class.java).apply {
            this.action = action
        }
        runCatching { context.startService(intent) }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(mediaAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            activeFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            activeFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "android::DocumentReaderWakeLock",
            ).apply { setReferenceCounted(false) }
        }
        wakeLock?.acquire(30 * 60 * 1000L)
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            runCatching { wakeLock?.release() }
        }
    }
}
