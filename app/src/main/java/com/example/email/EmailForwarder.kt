package com.example.email

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

/**
 * Reenvía por correo (SMTP) el contenido de un mensaje/nota de voz/llamada detectado.
 *
 * Requiere que [SecureCredentialStore] tenga un correo remitente + contraseña de aplicación
 * configurados, y que exista una dirección de destino. No bloquea la lectura por voz: se
 * ejecuta en una corrutina aparte y cualquier error solo queda en el log, nunca interrumpe
 * la reproducción de audio.
 */
class EmailForwarder(private val credentialStore: SecureCredentialStore) {

    suspend fun sendMessageNotice(
        destinationEmail: String,
        sender: String,
        body: String,
        kindLabel: String,
    ): Boolean = withContext(Dispatchers.IO) {
        if (destinationEmail.isBlank()) return@withContext false
        if (!credentialStore.hasCredentials()) {
            Log.w(TAG, "No hay credenciales SMTP configuradas; no se reenvía el mensaje.")
            return@withContext false
        }

        val timestamp = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        val subject = "android · $kindLabel de $sender"
        val textBody = buildString {
            appendLine("Remitente: $sender")
            appendLine("Tipo: $kindLabel")
            appendLine("Hora: $timestamp")
            appendLine()
            appendLine(body)
        }

        runCatching {
            val props = Properties().apply {
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.host", credentialStore.smtpHost)
                put("mail.smtp.port", credentialStore.smtpPort.toString())
                put("mail.smtp.ssl.trust", credentialStore.smtpHost)
            }

            val session = Session.getInstance(
                props,
                object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication =
                        PasswordAuthentication(credentialStore.senderEmail, credentialStore.senderAppPassword)
                },
            )

            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(credentialStore.senderEmail))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(destinationEmail))
                setSubject(subject)
                setText(textBody)
            }

            Transport.send(message)
            true
        }.onFailure { error ->
            Log.e(TAG, "Fallo al reenviar por correo", error)
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "EmailForwarder"
    }
}
