package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object VoiceNoteTranscriber {

    @Volatile
    private var model: Model? = null

    suspend fun transcribe(context: Context, opusFile: File): String = withContext(Dispatchers.IO) {
        try {
            val pcm16k = decodeOpusToPcm16k(opusFile)
            if (pcm16k.isEmpty()) return@withContext "[Audio vacio o no decodificable]"

            val dir = File(context.filesDir, "vosk_model")
            val okModel = File(dir, "am/final.mdl").exists() &&
                File(dir, "conf/mfcc.conf").exists() &&
                (File(dir, "graph/HCLG.fst").exists() || File(dir, "graph/Gr.fst").exists())
            if (!okModel) {
                dir.deleteRecursively()
                unpackAssets(context, dir)
            }

            val m = model ?: Model(dir.absolutePath).also { model = it }
            val recognizer = Recognizer(m, 16000.0f)
            val buf = ByteArray(4096)
            val sb = StringBuilder()
            var pos = 0

            while (pos < pcm16k.size) {
                val len = minOf(buf.size, pcm16k.size - pos)
                System.arraycopy(pcm16k, pos, buf, 0, len)
                pos += len
                if (recognizer.acceptWaveForm(buf, len)) {
                    val txt = JSONObject(recognizer.result).optString("text")
                    if (txt.isNotBlank()) sb.append(txt).append(" ")
                }
            }
            val finalTxt = JSONObject(recognizer.finalResult).optString("text")
            if (finalTxt.isNotBlank()) sb.append(finalTxt)
            recognizer.close()
            val res = sb.toString().trim()
            if (res.isBlank()) "[No se reconocio voz]" else res
        } catch (t: Throwable) {
            t.printStackTrace()
            "[Error transcripcion: ${t.javaClass.simpleName}]"
        }
    }

    private fun unpackAssets(context: Context, targetDir: File) {
        targetDir.mkdirs()
        val roots = listOf("am", "conf", "graph", "ivector", "README")
        for (item in roots) copyAsset(context, item, File(targetDir, item))
    }

    private fun copyAsset(context: Context, path: String, dest: File) {
        val children = context.assets.list(path)
        if (children.isNullOrEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        } else {
            dest.mkdirs()
            for (child in children) {
                val childPath = if (path.isEmpty()) child else "$path/$child"
                copyAsset(context, childPath, File(dest, child))
            }
        }
    }

    private fun decodeOpusToPcm16k(file: File): ByteArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
        } catch (_: Exception) {
            extractor.release()
            return ByteArray(0)
        }
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            return ByteArray(0)
        }
        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val out = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        var outSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 16000
        var outChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    val sampleSize = extractor.readSampleData(inBuf, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 10000)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val of = codec.outputFormat
                outSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                outChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                pcmEncoding = if (of.containsKey(MediaFormat.KEY_PCM_ENCODING))
                    of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                else AudioFormat.ENCODING_PCM_16BIT
            } else if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)!!
                val chunk = ByteArray(info.size)
                outBuf.position(info.offset)
                outBuf.get(chunk, 0, info.size)
                out.write(chunk)
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }

        codec.stop()
        codec.release()
        extractor.release()

        val raw = out.toByteArray()
        var samples: ShortArray
        if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val floats = FloatArray(raw.size / 4)
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
            samples = ShortArray(floats.size) { i ->
                (floats[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
        } else {
            samples = ShortArray(raw.size / 2)
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        }

        if (outChannels > 1) {
            val mono = ShortArray(samples.size / outChannels)
            for (i in mono.indices) {
                var sum = 0
                for (c in 0 until outChannels) sum += samples[i * outChannels + c]
                mono[i] = (sum / outChannels).toShort()
            }
            samples = mono
        }

        if (outSampleRate != 16000 && samples.isNotEmpty()) {
            val ratio = outSampleRate / 16000.0
            val newLen = (samples.size / ratio).toInt()
            val resampled = ShortArray(newLen)
            for (i in 0 until newLen) {
                resampled[i] = samples[(i * ratio).toInt().coerceIn(0, samples.size - 1)]
            }
            samples = resampled
        }

        val pcm = ByteArray(samples.size * 2)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
        return pcm
    }
}
