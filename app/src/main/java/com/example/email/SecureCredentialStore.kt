package com.example.email

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Guarda las credenciales SMTP (correo remitente + contraseña de aplicación) cifradas con una
 * llave del Android Keystore. Nunca se guardan en SharedPreferences normales ni en DataStore.
 *
 * IMPORTANTE (dile esto a quien use la app): usa un correo "remitente" dedicado y, si es Gmail,
 * una "contraseña de aplicación" (App Password) generada en la cuenta de Google — nunca la
 * contraseña real de esa cuenta. Si alguien accede al teléfono desbloqueado, esta llave vive en
 * el Keystore del sistema, pero igual conviene minimizar qué cuenta usas como remitente.
 */
class SecureCredentialStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "android_secure_credentials",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var smtpHost: String
        get() = prefs.getString(KEY_SMTP_HOST, DEFAULT_SMTP_HOST) ?: DEFAULT_SMTP_HOST
        set(value) = prefs.edit().putString(KEY_SMTP_HOST, value.ifBlank { DEFAULT_SMTP_HOST }).apply()

    var smtpPort: Int
        get() = prefs.getInt(KEY_SMTP_PORT, DEFAULT_SMTP_PORT)
        set(value) = prefs.edit().putInt(KEY_SMTP_PORT, value).apply()

    var senderEmail: String
        get() = prefs.getString(KEY_SENDER_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SENDER_EMAIL, value.trim()).apply()

    /** Contraseña de aplicación del remitente (no la contraseña principal de esa cuenta). */
    var senderAppPassword: String
        get() = prefs.getString(KEY_SENDER_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SENDER_PASSWORD, value).apply()

    fun hasCredentials(): Boolean = senderEmail.isNotBlank() && senderAppPassword.isNotBlank()

    /** Clave de la API de Whatabot (https://whatabot.io) para enviar mensajes de WhatsApp. */
    var whatabotApiKey: String
        get() = prefs.getString(KEY_WHATABOT_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WHATABOT_API_KEY, value.trim()).apply()

    fun hasWhatabotApiKey(): Boolean = whatabotApiKey.isNotBlank()

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_SMTP_HOST = "smtp_host"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SENDER_EMAIL = "sender_email"
        private const val KEY_SENDER_PASSWORD = "sender_app_password"
        private const val KEY_WHATABOT_API_KEY = "whatabot_api_key"
        const val DEFAULT_SMTP_HOST = "smtp.gmail.com"
        const val DEFAULT_SMTP_PORT = 587
    }
}
