package com.example.email

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class WhatabotForwarder(private val credentialStore: SecureCredentialStore) {

    suspend fun sendMessage(
        phone: String,
        body: String,
        apiKeyOverride: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val apiKey = apiKeyOverride?.takeIf { it.isNotBlank() } ?: credentialStore.whatabotApiKey
        if (apiKey.isBlank()) {
            Log.w(TAG, "No hay ApiKey de Whatabot configurada; no se envía el mensaje.")
            return@withContext false
        }
        val normalizedPhone = normalizePhone(phone)
        if (normalizedPhone.isBlank()) {
            Log.w(TAG, "Número de destino vacío o inválido; no se envía el mensaje.")
            return@withContext false
        }
        val parts = splitIntoChunks(body, MAX_CHARS_PER_MESSAGE)
        var allOk = true
        for ((index, part) in parts.withIndex()) {
            val ok = sendSinglePartWithRetries(apiKey, normalizedPhone, part)
            if (!ok) allOk = false
            if (index != parts.lastIndex) delay(DELAY_BETWEEN_PARTS_MS)
        }
        allOk
    }

    suspend fun sendImage(
        phone: String,
        base64Image: String,
        apiKeyOverride: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val apiKey = apiKeyOverride?.takeIf { it.isNotBlank() } ?: credentialStore.whatabotApiKey
        if (apiKey.isBlank()) {
            Log.w(TAG, "No hay ApiKey de Whatabot configurada; no se envía la imagen.")
            return@withContext false
        }
        val normalizedPhone = normalizePhone(phone)
        if (normalizedPhone.isBlank()) {
            Log.w(TAG, "Número de destino vacío o inválido; no se envía la imagen.")
            return@withContext false
        }
        val url = URL(IMAGE_ENDPOINT)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = IMAGE_TIMEOUT_MS
            readTimeout = IMAGE_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return@withContext try {
            val payload = JSONObject().apply {
                put("ApiKey", apiKey)
                put("Phone", normalizedPhone)
                put("Base64Image", base64Image)
            }
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }
            val code = connection.responseCode
            if (code in 200..299) {
                Log.d(TAG, "Imagen enviada a Whatabot (código $code).")
                true
            } else {
                Log.e(TAG, "Whatabot rechazó la imagen (código $code).")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error de red enviando imagen a Whatabot", e)
            false
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun sendSinglePartWithRetries(apiKey: String, phone: String, text: String): Boolean {
        var attempt = 0
        while (attempt < MAX_ATTEMPTS) {
            attempt++
            val result = runCatching { postOnce(apiKey, phone, text) }
            val code = result.getOrNull()
            when {
                result.isFailure -> {
                    Log.w(TAG, "Fallo de red enviando a Whatabot (intento $attempt)", result.exceptionOrNull())
                }
                code != null && code in 200..299 -> return true
                code == 429 || code == 502 || code == 503 -> {
                    Log.w(TAG, "Whatabot respondió $code (intento $attempt), reintentando...")
                }
                else -> {
                    Log.e(TAG, "Whatabot respondió $code, no se reintenta.")
                    return false
                }
            }
            if (attempt < MAX_ATTEMPTS) delay(RETRY_DELAY_MS)
        }
        return false
    }

    private fun postOnce(apiKey: String, phone: String, text: String): Int {
        val url = URL(ENDPOINT)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val payload = JSONObject().apply {
                put("ApiKey", apiKey)
                put("Phone", phone)
                put("Text", text)
            }
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizePhone(raw: String): String {
        val digits = raw.filter(Char::isDigit)
        return if (digits.length == 10 && digits.startsWith("3")) "57$digits" else digits
    }

    private fun splitIntoChunks(text: String, maxChars: Int): List<String> {
        val trimmed = text.trim()
        if (trimmed.length <= maxChars) return listOf(trimmed)
        val chunks = mutableListOf<String>()
        var remaining = trimmed
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxChars) {
                chunks += remaining
                break
            }
            val window = remaining.substring(0, maxChars)
            val breakAt = window.lastIndexOfAny(charArrayOf('\n', ' ')).let { if (it <= 0) maxChars else it }
            chunks += remaining.substring(0, breakAt).trim()
            remaining = remaining.substring(breakAt).trim()
        }
        return chunks.filter { it.isNotBlank() }
    }

    companion object {
        private const val TAG = "WhatabotForwarder"
        private const val ENDPOINT = "https://api.whatabot.io/Whatsapp/RequestSendMessage"
        private const val IMAGE_ENDPOINT = "https://api.whatabot.io/Whatsapp/SendImage"
        private const val MAX_CHARS_PER_MESSAGE = 200
        private const val DELAY_BETWEEN_PARTS_MS = 3500L
        private const val TIMEOUT_MS = 7500
        private const val IMAGE_TIMEOUT_MS = 20000
        private const val MAX_ATTEMPTS = 3
        private const val RETRY_DELAY_MS = 4000L
    }
}
