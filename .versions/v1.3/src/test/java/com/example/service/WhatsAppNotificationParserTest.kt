package com.example.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppNotificationParserTest {

    @Test
    fun `parses Spanish text message cleanly`() {
        val parsed = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Carlos (2 mensajes)",
            rawBody = "Ya voy llegando a la esquina",
            postTime = 10_000L,
        )

        assertTrue(parsed is ParsedWhatsAppMessage.TextMessage)
        val msg = parsed as ParsedWhatsAppMessage.TextMessage
        assertEquals("Carlos", msg.sender)
        assertEquals("Ya voy llegando a la esquina", msg.body)
    }

    @Test
    fun `detects Spanish voice note with duration`() {
        val parsed = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Ana",
            rawBody = "🎤 Mensaje de voz (0:15)",
            postTime = 20_000L,
        )

        assertTrue(parsed is ParsedWhatsAppMessage.VoiceNote)
        val vn = parsed as ParsedWhatsAppMessage.VoiceNote
        assertEquals("Ana", vn.sender)
        assertEquals("15 segundos", vn.durationText)
    }

    @Test
    fun `detects generic English voice message with minutes`() {
        val parsed = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp.w4b",
            rawSender = "Trabajo",
            rawBody = "Voice message (1:25)",
            postTime = 30_000L,
        )

        assertTrue(parsed is ParsedWhatsAppMessage.VoiceNote)
        val vn = parsed as ParsedWhatsAppMessage.VoiceNote
        assertEquals("1 minuto y 25 segundos", vn.durationText)
    }

    @Test
    fun `ignores background checking notification`() {
        val parsed = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "WhatsApp",
            rawBody = "Buscando mensajes nuevos",
            postTime = 40_000L,
        )

        assertNull(parsed)
    }

    @Test
    fun `parses photo gif and sticker notifications cleanly`() {
        val photoOnly = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "📷 Foto",
            postTime = 50_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Foto", photoOnly.body)

        val photoCaption = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "📷 Mira esto",
            postTime = 60_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Foto: Mira esto", photoCaption.body)

        val gif = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "👾 GIF",
            postTime = 70_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("GIF", gif.body)

        val sticker = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "💟 Sticker",
            postTime = 80_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Sticker", sticker.body)

        val bareTagSticker = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "🏷 Sticker",
            postTime = 81_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Sticker", bareTagSticker.body)

        val bareHeartSticker = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Luis",
            rawBody = "💟",
            postTime = 82_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Sticker", bareHeartSticker.body)

        val realPhoto = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Mama Real",
            rawBody = "📷 Envió una foto.",
            postTime = 85_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Envió una foto.", realPhoto.body)

        val realVoice = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Mama Real",
            rawBody = "🎤 Envió un mensaje de voz. (0:40)",
            postTime = 86_000L,
        ) as ParsedWhatsAppMessage.VoiceNote
        assertEquals("40 segundos", realVoice.durationText)
    }

    @Test
    fun `parses incoming normal and WhatsApp calls and ignores ongoing calls`() {
        val phoneCallByNumber = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.google.android.dialer",
            rawCaller = "312444556",
            rawBody = "Llamada entrante",
            postTime = 90_000L,
        )
        assertTrue(phoneCallByNumber != null)
        assertFalse(phoneCallByNumber!!.isWhatsAppCall)
        assertEquals("número 3 1 2 4 4 4 5 5 6", phoneCallByNumber.spokenCaller)

        val waCall = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.whatsapp",
            rawCaller = "Mamá",
            rawBody = "Videollamada entrante",
            postTime = 100_000L,
        )
        assertTrue(waCall != null)
        assertTrue(waCall!!.isWhatsAppCall)
        assertTrue(waCall.isVideoCall)
        assertEquals("Mamá", waCall.spokenCaller)

        val ongoing = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.whatsapp",
            rawCaller = "Mamá",
            rawBody = "Llamada en curso",
            postTime = 110_000L,
        )
        assertNull(ongoing)
    }

    @Test
    fun `summarizes links cleanly for speech`() {
        val linkOnly = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Pedro",
            rawBody = "https://www.youtube.com/watch?v=abc123XYZ",
            postTime = 120_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("enlace de YouTube", linkOnly.body)

        val textWithLink = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Pedro",
            rawBody = "Mira esta ubicación https://maps.app.goo.gl/xyz123",
            postTime = 130_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Mira esta ubicación enlace de Google Maps", textWithLink.body)
    }

    @Test
    fun `parses documents contacts polls and collapses emoji floods`() {
        val doc = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Oficina",
            rawBody = "📄 Factura_enero.pdf",
            postTime = 140_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Documento: Factura_enero.pdf", doc.body)

        val contact = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Laura",
            rawBody = "👤 Juan Pérez",
            postTime = 150_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Contacto: Juan Pérez", contact.body)

        val poll = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Grupo",
            rawBody = "📊 ¿A qué hora nos vemos?",
            postTime = 160_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Encuesta: ¿A qué hora nos vemos?", poll.body)

        val emojis = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Ana",
            rawBody = "Jajaja 😂😂😂😂",
            postTime = 170_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Jajaja 😂", emojis.body)
    }

    @Test
    fun `deduplicator blocks duplicate keys within window`() {
        val dedup = NotificationDeduplicator(ttlMs = 5_000L)
        assertTrue(dedup.shouldProcess("key1", nowMs = 1_000L))
        assertFalse(dedup.shouldProcess("key1", nowMs = 3_000L))
        assertTrue(dedup.shouldProcess("key1", nowMs = 7_000L))
    }

    @Test
    fun `does not confuse chat reply actions with incoming call answer actions`() {
        assertFalse(WhatsAppNotificationParser.isIncomingCallActionLabel("Responder"))
        assertFalse(WhatsAppNotificationParser.isIncomingCallActionLabel("Reply"))
        assertTrue(WhatsAppNotificationParser.isIncomingCallActionLabel("Contestar"))
        assertTrue(WhatsAppNotificationParser.isIncomingCallActionLabel("Answer"))

        val textFromPhone = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "+57 300 1234567",
            rawBody = "uno",
            postTime = 180_000L,
        )
        assertTrue(textFromPhone is ParsedWhatsAppMessage.TextMessage)
        assertEquals("uno", (textFromPhone as ParsedWhatsAppMessage.TextMessage).body)
    }

    @Test
    fun `allows incoming Llamando when answer action present and ignores missed calls`() {
        val ringingCalling = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.hihonor.incallui",
            rawCaller = "3001234567",
            rawBody = "Llamando...",
            postTime = 200_000L,
            allowAmbiguousCallingText = true,
        )
        assertTrue(ringingCalling != null)
        assertEquals("número 3 0 0 1 2 3 4 5 6 7", ringingCalling!!.spokenCaller)

        val outgoingCalling = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.google.android.dialer",
            rawCaller = "Carlos",
            rawBody = "Llamando a Carlos",
            postTime = 210_000L,
            allowAmbiguousCallingText = false,
        )
        assertNull(outgoingCalling)

        val missedVoiceWa = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Mamá",
            rawBody = "Llamada de voz perdida",
            postTime = 220_000L,
        )
        assertNull(missedVoiceWa)

        val missedVideoWa = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Mamá",
            rawBody = "Videollamada perdida",
            postTime = 230_000L,
        )
        assertNull(missedVideoWa)

        val unansweredDialer = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.vivo.dialer",
            rawCaller = "312444556",
            rawBody = "Llamada sin contestar",
            postTime = 240_000L,
            allowAmbiguousCallingText = false,
        )
        assertNull(unansweredDialer)

        val fromScreening = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.android.server.telecom",
            rawCaller = "Mamá",
            rawBody = "Llamada entrante",
            postTime = 241_000L,
        )
        val fromDialer = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.hihonor.incallui",
            rawCaller = "Mamá",
            rawBody = "Llamada entrante",
            postTime = 241_500L,
        )
        assertEquals(fromScreening?.dedupKey, fromDialer?.dedupKey)
    }

    @Test
    fun `matches OEM dialer packages and parses generic incoming call fallback`() {
        assertTrue(WhatsAppNotificationParser.isDialerPackageName("com.hihonor.incallui"))
        assertTrue(WhatsAppNotificationParser.isDialerPackageName("com.custom.oem.dialer"))
        assertTrue(WhatsAppNotificationParser.isDialerPackageName("com.vendor.telecom"))
        assertFalse(WhatsAppNotificationParser.isDialerPackageName("com.whatsapp"))
        assertFalse(WhatsAppNotificationParser.isDialerPackageName("com.spotify.music"))

        val fallback = WhatsAppNotificationParser.parseRawCall(
            packageName = "com.android.server.telecom",
            rawCaller = "Llamada entrante",
            rawBody = "Llamada entrante",
            postTime = 250_000L,
            allowAmbiguousCallingText = true,
        )
        assertTrue(fallback != null)
        assertFalse(fallback!!.isWhatsAppCall)
        assertEquals("Llamada entrante", fallback.spokenCaller)
    }

    @Test
    fun `ignores outgoing WhatsApp video and media sending notifications`() {
        assertNull(
            WhatsAppNotificationParser.parseRaw(
                packageName = "com.whatsapp",
                rawSender = "WhatsApp",
                rawBody = "Sending video (42%)",
                postTime = 260_000L,
            ),
        )
        assertNull(
            WhatsAppNotificationParser.parseRaw(
                packageName = "com.whatsapp",
                rawSender = "Sending video",
                rawBody = "Carlos",
                postTime = 261_000L,
            ),
        )
        assertNull(
            WhatsAppNotificationParser.parseRaw(
                packageName = "com.whatsapp",
                rawSender = "Carlos",
                rawBody = "Enviando video...",
                postTime = 262_000L,
            ),
        )
        assertNull(
            WhatsAppNotificationParser.parseRaw(
                packageName = "com.whatsapp",
                rawSender = "WhatsApp",
                rawBody = "Enviando 1 video a Mamá",
                postTime = 263_000L,
            ),
        )
        assertNull(
            WhatsAppNotificationParser.parseRaw(
                packageName = "com.whatsapp",
                rawSender = "WhatsApp",
                rawBody = "Comprimiendo video...",
                postTime = 264_000L,
            ),
        )

        val incomingVideo = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Carlos",
            rawBody = "🎥 Video",
            postTime = 265_000L,
            allowOutgoingMediaCheck = false,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Video", incomingVideo.body)

        val incomingChatText = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Carlos",
            rawBody = "Enviando video",
            postTime = 266_000L,
            allowOutgoingMediaCheck = false,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Enviando video", incomingChatText.body)

        val incomingChatSentence = WhatsAppNotificationParser.parseRaw(
            packageName = "com.whatsapp",
            rawSender = "Carlos",
            rawBody = "Hola, ya estoy enviando el video",
            postTime = 267_000L,
        ) as ParsedWhatsAppMessage.TextMessage
        assertEquals("Hola, ya estoy enviando el video", incomingChatSentence.body)
    }
}
