package com.example.email

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class TelegramForwarder {

    suspend fun sendMessage(token: String, chatId: String, body: String): Boolean =
        withContext(Dispatchers.IO) {
            if (token.isBlank() || chatId.isBlank()) return@withContext false
            val cleanToken = token.trim()
            val cleanChatId = chatId.trim()
            val url = runCatching { URL("https://api.telegram.org/bot$cleanToken/sendMessage") }.getOrNull()
                ?: return@withContext false
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            }
            return@withContext try {
                val params = "chat_id=${URLEncoder.encode(cleanChatId, "UTF-8")}&text=${URLEncoder.encode(body, "UTF-8")}"
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { w ->
                    w.write(params)
                    w.flush()
                }
                val code = connection.responseCode
                if (code in 200..299) {
                    Log.d("TelegramForwarder", "Enviado OK")
                    true
                } else {
                    Log.e("TelegramForwarder", "Error HTTP $code")
                    false
                }
            } catch (e: Exception) {
                Log.e("TelegramForwarder", "Error red", e)
                false
            } finally {
                connection.disconnect()
            }
        }

    suspend fun sendPhoto(token: String, chatId: String, jpegBytes: ByteArray): Boolean =
        withContext(Dispatchers.IO) {
            if (token.isBlank() || chatId.isBlank() || jpegBytes.isEmpty()) return@withContext false
            val cleanToken = token.trim()
            val cleanChatId = chatId.trim()
            val url = runCatching { URL("https://api.telegram.org/bot$cleanToken/sendPhoto") }.getOrNull()
                ?: return@withContext false

            val boundary = "----androidBoundary" + System.currentTimeMillis()
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            return@withContext try {
                connection.outputStream.use { os ->
                    fun writeText(s: String) = os.write(s.toByteArray(Charsets.UTF_8))

                    writeText("--$boundary\r\n")
                    writeText("Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n")
                    writeText("$cleanChatId\r\n")

                    writeText("--$boundary\r\n")
                    writeText("Content-Disposition: form-data; name=\"photo\"; filename=\"foto.jpg\"\r\n")
                    writeText("Content-Type: image/jpeg\r\n\r\n")
                    os.write(jpegBytes)
                    writeText("\r\n")

                    writeText("--$boundary--\r\n")
                    os.flush()
                }
                val code = connection.responseCode
                if (code in 200..299) {
                    Log.d("TelegramForwarder", "Foto enviada OK")
                    true
                } else {
                    Log.e("TelegramForwarder", "Error HTTP foto $code")
                    false
                }
            } catch (e: Exception) {
                Log.e("TelegramForwarder", "Error red foto", e)
                false
            } finally {
                connection.disconnect()
            }
        }
}
