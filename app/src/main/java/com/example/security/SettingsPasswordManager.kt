package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Utilidad para proteger la pantalla de Ajustes con una contraseña local.
 *
 * Solo se guarda un hash (SHA-256 con salt), nunca la contraseña en texto plano. Esto
 * protege el acceso a la UI de configuración en este dispositivo; no es un sistema de
 * autenticación remoto ni reemplaza el bloqueo de pantalla del teléfono.
 */
object SettingsPasswordManager {

    /** Genera el valor que se guarda en AppSettings.settingsPasswordHash. Vacío = sin contraseña. */
    fun hash(password: String): String {
        if (password.isBlank()) return ""
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val digest = sha256(salt + password.toByteArray(Charsets.UTF_8))
        return salt.toHex() + ":" + digest.toHex()
    }

    /** Comprueba [password] contra un hash guardado previamente con [hash]. */
    fun verify(password: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return true // no hay contraseña configurada todavía
        val parts = storedHash.split(":")
        if (parts.size != 2) return false
        val salt = parts[0].hexToBytes() ?: return false
        val expected = parts[1]
        val actual = sha256(salt + password.toByteArray(Charsets.UTF_8)).toHex()
        return constantTimeEquals(actual, expected)
    }

    fun isPasswordSet(storedHash: String): Boolean = storedHash.isNotBlank()

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return runCatching {
            ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var result = 0
        for (i in a.indices) result = result or (a[i].code xor b[i].code)
        return result == 0
    }
}
