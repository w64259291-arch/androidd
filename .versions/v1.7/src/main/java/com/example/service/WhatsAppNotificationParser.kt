package com.example.service

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification

sealed interface ParsedWhatsAppMessage {
    val packageName: String
    val sender: String
    val rawText: String
    val dedupKey: String

    data class TextMessage(
        override val packageName: String,
        override val sender: String,
        val body: String,
        override val rawText: String,
        override val dedupKey: String,
    ) : ParsedWhatsAppMessage

    data class VoiceNote(
        override val packageName: String,
        override val sender: String,
        val durationText: String?,
        override val rawText: String,
        override val dedupKey: String,
    ) : ParsedWhatsAppMessage

    data class IncomingCall(
        override val packageName: String,
        override val sender: String,
        val isWhatsAppCall: Boolean,
        val isVideoCall: Boolean,
        val spokenCaller: String,
        override val rawText: String,
        override val dedupKey: String,
    ) : ParsedWhatsAppMessage
}

object WhatsAppNotificationParser {

    val SUPPORTED_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
    )

    private val DIALER_PACKAGES = setOf(
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.phone",
        "com.android.contacts",
        "com.miui.phone",
        "com.oplus.dialer",
        "com.motorola.dialer",
        "com.vivo.dialer",
        "com.vivo.incallui",
        "com.vivo.phone",
        "com.bbk.incallui",
        "com.hihonor.incallui",
        "com.hihonor.dialer",
        "com.hihonor.contacts",
        "com.huawei.incallui",
        "com.huawei.contacts",
        "com.huawei.phone",
        "com.mediatek.incallui",
        "com.qualcomm.qti.telephonyservice",
    )

    private val IGNORED_TITLES = listOf(
        "whatsapp",
        "whatsapp business",
        "whatsapp web",
    )

    private val IGNORED_BODIES = listOf(
        "buscando mensajes nuevos",
        "checking for new messages",
        "conectado a whatsapp web",
        "whatsapp web is currently active",
        "llamada en curso",
        "ongoing call",
        "en llamada",
        "respaldando mensajes",
        "backing up messages",
        "llamada de voz perdida",
        "videollamada perdida",
        "llamada perdida",
        "llamadas perdidas",
        "missed voice call",
        "missed video call",
        "missed call",
        "llamada sin contestar",
    )

    private val OUTGOING_UPLOAD_KEYWORDS = listOf(
        "sending video",
        "sending photo",
        "sending image",
        "sending audio",
        "sending media",
        "sending file",
        "sending document",
        "sending gif",
        "sending sticker",
        "sending status",
        "sending message",
        "sending voice",
        "enviando video",
        "enviando vídeo",
        "enviando foto",
        "enviando imagen",
        "enviando audio",
        "enviando multimedia",
        "enviando archivo",
        "enviando documento",
        "enviando gif",
        "enviando sticker",
        "enviando estado",
        "enviando mensaje",
        "enviando nota de voz",
        "subiendo video",
        "subiendo vídeo",
        "uploading",
        "comprimiendo",
        "compressing",
        "preparando video",
        "preparando vídeo",
        "preparing video",
        "procesando video",
        "procesando vídeo",
        "processing video",
        "esperando para enviar",
        "waiting to send",
        "sending...",
        "enviando...",
    )

    private val OUTGOING_MEDIA_REGEX = Regex(
        """^(?:enviando|sending|subiendo|uploading|preparando|preparing|comprimiendo|compressing|procesando|processing|descargando|downloading|esperando\s+para\s+enviar|waiting\s+to\s+send)(?:\s+\d+(?:\s+(?:de|of)\s+\d+)?)?(?:\s+(?:video|v[ií]deo|videos|v[ií]deos|foto|fotos|photo|photos|imagen|im[aá]genes|image|images|audio|audios|nota\s+de\s+voz|voice\s+message|archivo|archivos|file|files|documento|documentos|document|documents|multimedia|media|gif|gifs|sticker|stickers|estado|status|mensaje|mensajes|message|messages))?(?:\s+(?:a|para|to)\s+.*|\s*[:\-•·(].*|\s+\d+%|\s*\.{1,3}|\s*…)?$""",
        RegexOption.IGNORE_CASE,
    )

    private val INCOMING_CALL_INDICATORS = listOf(
        "llamada entrante",
        "videollamada entrante",
        "llamada de voz entrante",
        "llamada de whatsapp entrante",
        "videollamada de whatsapp entrante",
        "incoming voice call",
        "incoming video call",
        "incoming call",
        "te está llamando",
        "te esta llamando",
        "is calling",
        "chamada recebida",
        "chamada de vídeo",
        "appel entrant",
        "ringing",
        "sonando",
        "timbrando",
    )

    private val MISSED_OR_ENDED_CALL_INDICATORS = listOf(
        "llamada perdida",
        "llamada de voz perdida",
        "videollamada perdida",
        "llamadas perdidas",
        "videollamadas perdidas",
        "llamada sin contestar",
        "sin contestar",
        "no contestada",
        "no atendida",
        "llamada rechazada",
        "llamada cancelada",
        "llamada finalizada",
        "llamada terminada",
        "missed call",
        "missed voice call",
        "missed video call",
        "missed calls",
        "unanswered call",
        "declined call",
        "call ended",
        "buzón de voz",
        "buzon de voz",
        "correo de voz",
        "voicemail",
    )

    private val ONGOING_OR_OUTGOING_CALL_INDICATORS = listOf(
        "llamada en curso",
        "videollamada en curso",
        "ongoing call",
        "en llamada",
        "marcando",
        "dialing",
        "esperando",
        "en espera",
        "on hold",
        "silenciar",
        "altavoz activado",
    )

    private val GENERIC_CALL_TITLES = setOf(
        "llamada",
        "llamada de voz",
        "videollamada",
        "llamada de whatsapp",
        "videollamada de whatsapp",
        "whatsapp",
        "whatsapp business",
        "call",
        "voice call",
        "video call",
        "teléfono",
        "telefono",
        "phone",
    )

    private val ANSWER_ACTION_KEYWORDS = listOf(
        "contestar",
        "responder llamada",
        "aceptar llamada",
        "aceptar",
        "answer",
        "accept",
    )

    private val VOICE_NOTE_KEYWORDS = listOf(
        "mensaje de voz",
        "nota de voz",
        "voice message",
        "mensagem de voz",
        "message vocal",
        "sprachnachricht",
        "🎤",
    )

    private val DURATION_REGEX = Regex("""\((\d{1,2}:\d{2})\)""")
    private val GENERIC_AUDIO_REGEX = Regex("""^(?:🎤\s*)?(?:audio|mensaje de voz|nota de voz|voice message)(?:\s*\(\d{1,2}:\d{2}\))?$""", RegexOption.IGNORE_CASE)
    private val CALL_TIMER_REGEX = Regex("""\b\d{1,2}:\d{2}\b""")
    private val SUMMARY_COUNT_REGEX = Regex("""^\d+\s+(?:nuevos?\s+)?(?:mensajes?|messages?)(?:\s+(?:de|en|from|in)\s+.*)?$""", RegexOption.IGNORE_CASE)

    fun isSupportedCallOrMessagePackage(packageName: String?): Boolean {
        if (packageName == null) return false
        return packageName in SUPPORTED_PACKAGES || isDialerPackageName(packageName)
    }

    internal fun isDialerPackageName(packageName: String): Boolean {
        if (packageName in DIALER_PACKAGES) return true
        val lower = packageName.lowercase()
        return lower.contains("dialer") ||
            lower.contains("incallui") ||
            lower.endsWith(".telecom") ||
            lower.endsWith(".phone")
    }

    fun parse(sbn: StatusBarNotification): ParsedWhatsAppMessage? {
        val pkg = sbn.packageName ?: return null
        val notification = sbn.notification ?: return null

        val isWhatsApp = pkg in SUPPORTED_PACKAGES
        val isCallCategory = notification.category == Notification.CATEGORY_CALL
        val isDialer = isDialerPackageName(pkg)
        val hasFullScreenIntent = notification.fullScreenIntent != null
        val tickerText = notification.tickerText?.toString()?.trim()?.takeIf { it.isNotBlank() }

        val extras = notification.extras ?: Bundle.EMPTY
        @Suppress("DEPRECATION")
        val hasChatMessages = !extras.getParcelableArray(Notification.EXTRA_MESSAGES).isNullOrEmpty()
        val hasReplyAction = notification.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true

        val hasAnswerIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras.containsKey(Notification.EXTRA_ANSWER_INTENT)
        } else {
            false
        }
        val hasDeclineAction = hasCallDeclineAction(notification)
        val hasAnswerAction = !hasChatMessages && !hasReplyAction && hasCallAnswerAction(
            notification = notification,
            allowResponderKeyword = isCallCategory || isDialer || hasDeclineAction || hasFullScreenIntent,
        )
        val hasIncomingAction = hasAnswerIntent || hasAnswerAction

        val mayBeCall = !hasChatMessages && !hasReplyAction &&
            (isCallCategory || isDialer || hasIncomingAction || hasFullScreenIntent)

        if (!isWhatsApp && !mayBeCall) return null

        if (notification.category == Notification.CATEGORY_MISSED_CALL && !hasIncomingAction) {
            return null
        }

        if (mayBeCall) {
            val call = parseCallNotification(
                packageName = pkg,
                extras = extras,
                tickerText = tickerText,
                postTime = sbn.postTime,
                isCallCategory = isCallCategory,
                hasIncomingAction = hasIncomingAction,
                hasFullScreenIntent = hasFullScreenIntent,
                isDialer = isDialer,
            )
            if (call != null) return call
            if (!isWhatsApp) return null
        }

        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null
        if (!isWhatsApp) return null
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return null
        if ((notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return null
        if (isProgressNotification(notification, extras)) return null

        val (sender, body, resolvedTime) = extractSenderBodyAndTime(extras, sbn.postTime) ?: return null
        if (!hasChatMessages && !hasReplyAction) {
            val lowerBody = body.lowercase()
            val lowerSender = sender.lowercase()
            if (MISSED_OR_ENDED_CALL_INDICATORS.any { lowerBody.contains(it) || lowerSender.contains(it) } ||
                ONGOING_OR_OUTGOING_CALL_INDICATORS.any { lowerBody.contains(it) } ||
                isOutgoingUploadNotification(sender, body)
            ) {
                return null
            }
        }

        return parseRaw(
            packageName = pkg,
            rawSender = sender,
            rawBody = body,
            postTime = resolvedTime,
            allowOutgoingMediaCheck = !hasChatMessages && !hasReplyAction,
        )
    }

    fun parseAllForPending(sbn: StatusBarNotification): List<PendingUnreadItem> {
        val pkg = sbn.packageName ?: return emptyList()
        val notification = sbn.notification ?: return emptyList()
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return emptyList()
        if (pkg !in SUPPORTED_PACKAGES) return emptyList()
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return emptyList()
        if ((notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return emptyList()
        if (notification.category == Notification.CATEGORY_CALL) return emptyList()

        val extras = notification.extras ?: return emptyList()
        if (isProgressNotification(notification, extras)) return emptyList()
        val sbnKey = sbn.key ?: return emptyList()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val extracted = messages.takeLast(6).mapNotNull { rawObj ->
                val bundle = rawObj as? Bundle ?: return@mapNotNull null
                val msgText = extractMessageBundleText(bundle) ?: return@mapNotNull null
                val msgSender = extractMessageSender(bundle)
                val resolvedSender = when {
                    !conversationTitle.isNullOrBlank() && !msgSender.isNullOrBlank() &&
                        conversationTitle != msgSender -> "$msgSender en $conversationTitle"
                    !msgSender.isNullOrBlank() -> msgSender
                    !conversationTitle.isNullOrBlank() -> conversationTitle
                    !title.isNullOrBlank() -> title
                    else -> "WhatsApp"
                }
                val msgTime = bundle.getLong("time", 0L).takeIf { it > 0L } ?: sbn.postTime
                val parsed = parseRaw(
                    packageName = pkg,
                    rawSender = resolvedSender,
                    rawBody = msgText,
                    postTime = msgTime,
                    allowOutgoingMediaCheck = false,
                ) ?: return@mapNotNull null
                PendingUnreadItem(
                    sbnKey = sbnKey,
                    parsed = parsed,
                    arrivedAtMs = msgTime,
                )
            }
            if (extracted.isNotEmpty()) return extracted
        }

        val single = parse(sbn) ?: return emptyList()
        if (single is ParsedWhatsAppMessage.IncomingCall) return emptyList()
        return listOf(
            PendingUnreadItem(
                sbnKey = sbnKey,
                parsed = single,
                arrivedAtMs = sbn.postTime,
            ),
        )
    }

    private fun isProgressNotification(notification: Notification, extras: Bundle): Boolean {
        if (notification.category == Notification.CATEGORY_PROGRESS) return true
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return true
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) return true
        return false
    }

    internal fun isOutgoingUploadNotification(rawSender: String, rawBody: String): Boolean {
        val sender = cleanSender(rawSender).trim()
        val body = rawBody.trim()
        val lowerSender = sender.lowercase()
        val lowerBody = body.lowercase()
        if (OUTGOING_MEDIA_REGEX.matches(sender)) return true
        if (OUTGOING_MEDIA_REGEX.matches(body)) return true
        if (OUTGOING_UPLOAD_KEYWORDS.any { lowerSender.contains(it) || lowerBody.contains(it) }) {
            return true
        }
        return false
    }

    private fun parseCallNotification(
        packageName: String,
        extras: Bundle,
        tickerText: String?,
        postTime: Long,
        isCallCategory: Boolean,
        hasIncomingAction: Boolean,
        hasFullScreenIntent: Boolean,
        isDialer: Boolean,
    ): ParsedWhatsAppMessage.IncomingCall? {
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
            ?: tickerText
            ?: "").toString().trim()
        val rawTitle = extractCallCallerName(extras, tickerText)
            ?: text.takeIf { it.isNotBlank() }
            ?: if (isCallCategory || hasIncomingAction || hasFullScreenIntent) "Llamada entrante" else return null

        val lowerText = text.lowercase()
        val lowerTitle = rawTitle.lowercase()

        if (MISSED_OR_ENDED_CALL_INDICATORS.any { lowerText.contains(it) || lowerTitle.contains(it) }) {
            return null
        }
        if (ONGOING_OR_OUTGOING_CALL_INDICATORS.any { lowerText.contains(it) || lowerTitle.contains(it) }) {
            return null
        }
        val matchesIncomingText = INCOMING_CALL_INDICATORS.any { lowerText.contains(it) || lowerTitle.contains(it) }
        if (!hasIncomingAction && !matchesIncomingText && !hasFullScreenIntent && isOutgoingCallingText(lowerText)) {
            return null
        }
        if (!hasIncomingAction && !matchesIncomingText && !hasFullScreenIntent && isOutgoingCallingText(lowerTitle)) {
            return null
        }
        val hasChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (!hasIncomingAction && (CALL_TIMER_REGEX.containsMatchIn(text) || (!matchesIncomingText && hasChronometer))) {
            return null
        }

        val titleIsGenericCallLabel = INCOMING_CALL_INDICATORS.any { lowerTitle == it || lowerTitle.startsWith(it) } ||
            lowerTitle in GENERIC_CALL_TITLES ||
            isOutgoingCallingText(lowerTitle)
        val resolvedCaller = if (titleIsGenericCallLabel && text.isNotBlank() &&
            !INCOMING_CALL_INDICATORS.any { lowerText == it } &&
            lowerText !in GENERIC_CALL_TITLES &&
            !isOutgoingCallingText(lowerText)
        ) {
            text
        } else {
            rawTitle
        }

        val looksLikeIncomingCall = hasIncomingAction ||
            matchesIncomingText ||
            isCallCategory ||
            (isDialer && hasFullScreenIntent) ||
            hasFullScreenIntent
        if (!looksLikeIncomingCall) return null

        return parseRawCall(
            packageName = packageName,
            rawCaller = resolvedCaller,
            rawBody = text.ifBlank { "Llamada entrante" },
            postTime = postTime,
            allowAmbiguousCallingText = hasIncomingAction || matchesIncomingText || hasFullScreenIntent,
        )
    }

    private fun isOutgoingCallingText(lowerValue: String): Boolean {
        val trimmed = lowerValue.trim()
        if (trimmed.isBlank()) return false
        if (INCOMING_CALL_INDICATORS.any { trimmed.contains(it) }) return false
        return trimmed == "llamando" ||
            trimmed == "llamando..." ||
            trimmed == "calling" ||
            trimmed == "calling..." ||
            trimmed.startsWith("llamando a ") ||
            trimmed.startsWith("calling ")
    }

    fun isEndedOrOngoingCallNotification(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification ?: return false
        val extras = notification.extras ?: Bundle.EMPTY
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase() ?: ""
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: "").toString().lowercase()

        if (MISSED_OR_ENDED_CALL_INDICATORS.any { text.contains(it) || title.contains(it) }) {
            return true
        }
        if (ONGOING_OR_OUTGOING_CALL_INDICATORS.any { text.contains(it) || title.contains(it) }) {
            return true
        }
        val hasAnswerIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras.containsKey(Notification.EXTRA_ANSWER_INTENT)
        } else {
            false
        }
        val pkg = sbn.packageName ?: ""
        val isCallOrDialer = notification.category == Notification.CATEGORY_CALL ||
            isDialerPackageName(pkg) ||
            hasCallDeclineAction(notification)
        val hasAnswerAction = hasCallAnswerAction(
            notification = notification,
            allowResponderKeyword = isCallOrDialer,
        )
        if (hasAnswerIntent || hasAnswerAction) {
            return false
        }
        if (CALL_TIMER_REGEX.containsMatchIn(text) ||
            extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        ) {
            return true
        }
        if (notification.fullScreenIntent != null) {
            return false
        }
        return isOutgoingCallingText(text) || isOutgoingCallingText(title)
    }

    private fun hasCallDeclineAction(notification: Notification): Boolean {
        return notification.actions?.any { action ->
            if (!action.remoteInputs.isNullOrEmpty()) return@any false
            val label = action.title?.toString()?.lowercase()?.trim() ?: ""
            label.contains("rechazar") ||
                label.contains("declinar") ||
                label.contains("colgar") ||
                label.contains("decline") ||
                label.contains("reject")
        } == true
    }

    private fun hasCallAnswerAction(
        notification: Notification,
        allowResponderKeyword: Boolean,
    ): Boolean {
        return notification.actions?.any { action ->
            if (!action.remoteInputs.isNullOrEmpty()) return@any false
            val label = action.title?.toString()?.lowercase()?.trim() ?: return@any false
            if (isIncomingCallActionLabel(label)) return@any true
            allowResponderKeyword && (label == "responder" || label == "reply")
        } == true
    }

    internal fun isIncomingCallActionLabel(label: String): Boolean {
        val normalized = label.lowercase().trim()
        if (normalized.isBlank() || normalized == "responder" || normalized == "reply") {
            return false
        }
        return ANSWER_ACTION_KEYWORDS.any { normalized.contains(it) }
    }

    fun parseRawCall(
        packageName: String,
        rawCaller: String,
        rawBody: String,
        postTime: Long = 0L,
        allowAmbiguousCallingText: Boolean = false,
    ): ParsedWhatsAppMessage.IncomingCall? {
        val caller = cleanSender(rawCaller)
        if (caller.isBlank()) return null

        val lowerBody = rawBody.lowercase()
        if (MISSED_OR_ENDED_CALL_INDICATORS.any { lowerBody.contains(it) } ||
            ONGOING_OR_OUTGOING_CALL_INDICATORS.any { lowerBody.contains(it) } ||
            (!allowAmbiguousCallingText && isOutgoingCallingText(lowerBody))
        ) {
            return null
        }

        val isWhatsApp = packageName in SUPPORTED_PACKAGES
        val isVideo = lowerBody.contains("video") || lowerBody.contains("vídeo")
        val spokenCaller = formatCallerForSpeech(caller)
        val callScope = if (isWhatsApp) packageName else "phone"
        val dedupKey = "call|$callScope|$caller|${postTime / 15_000L}"

        return ParsedWhatsAppMessage.IncomingCall(
            packageName = packageName,
            sender = caller,
            isWhatsAppCall = isWhatsApp,
            isVideoCall = isVideo,
            spokenCaller = spokenCaller,
            rawText = rawBody.ifBlank { "Llamada entrante" },
            dedupKey = dedupKey,
        )
    }

    fun parseRaw(
        packageName: String,
        rawSender: String,
        rawBody: String,
        postTime: Long = 0L,
        allowOutgoingMediaCheck: Boolean = true,
    ): ParsedWhatsAppMessage? {
        val sender = cleanSender(rawSender)
        val body = rawBody.trim()
        if (sender.isBlank() || body.isBlank()) return null

        val lowerBody = body.lowercase()
        val lowerSender = sender.lowercase()
        if (lowerSender in IGNORED_TITLES &&
            (IGNORED_BODIES.any { lowerBody.contains(it) } ||
                OUTGOING_UPLOAD_KEYWORDS.any { lowerBody.contains(it) } ||
                OUTGOING_MEDIA_REGEX.matches(body) ||
                SUMMARY_COUNT_REGEX.matches(body))
        ) {
            return null
        }
        if (IGNORED_BODIES.any { lowerBody == it || lowerBody.startsWith(it) }) {
            return null
        }
        if (allowOutgoingMediaCheck && isOutgoingUploadNotification(sender, body)) {
            return null
        }
        if (INCOMING_CALL_INDICATORS.any { lowerBody.contains(it) }) {
            return parseRawCall(packageName, sender, body, postTime, allowAmbiguousCallingText = true)
        }

        val dedupKey = "$packageName|$sender|$body|${postTime / 3000L}"

        if (isVoiceNoteBody(body)) {
            val duration = extractDurationText(body)
            return ParsedWhatsAppMessage.VoiceNote(
                packageName = packageName,
                sender = sender,
                durationText = duration,
                rawText = body,
                dedupKey = dedupKey,
            )
        }

        val cleanText = sanitizeForSpeech(body)
        if (cleanText.isBlank()) return null

        return ParsedWhatsAppMessage.TextMessage(
            packageName = packageName,
            sender = sender,
            body = cleanText,
            rawText = body,
            dedupKey = dedupKey,
        )
    }

    internal fun formatCallerForSpeech(caller: String): String {
        val trimmed = caller.trim()
        val stripped = trimmed.replace(Regex("""[\s\-()+.]"""), "")
        val isPhoneNumber = stripped.length >= 6 && stripped.all { it.isDigit() }
        if (!isPhoneNumber) return trimmed

        val digitsSpaced = trimmed
            .replace("+", "más ")
            .map { ch -> if (ch.isDigit()) "$ch " else if (ch == '-' || ch == ' ') ", " else "" }
            .joinToString("")
            .replace(Regex("""(,\s*)+"""), ", ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim(',')
            .trim()
        return "número $digitsSpaced"
    }

    internal fun isVoiceNoteBody(body: String): Boolean {
        val trimmed = body.trim()
        val lower = trimmed.lowercase()
        if (VOICE_NOTE_KEYWORDS.any { lower.contains(it) }) {
            return true
        }
        return GENERIC_AUDIO_REGEX.matches(trimmed)
    }

    internal fun extractDurationText(body: String): String? {
        val match = DURATION_REGEX.find(body) ?: return null
        val parts = match.groupValues[1].split(":")
        if (parts.size != 2) return null
        val mins = parts[0].toIntOrNull() ?: return null
        val secs = parts[1].toIntOrNull() ?: return null
        return when {
            mins == 0 && secs > 0 -> "$secs segundos"
            mins == 1 && secs == 0 -> "1 minuto"
            mins > 1 && secs == 0 -> "$mins minutos"
            mins == 1 -> "1 minuto y $secs segundos"
            mins > 1 -> "$mins minutos y $secs segundos"
            else -> null
        }
    }

    private fun extractCallCallerName(extras: Bundle, tickerText: String? = null): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val callPerson = extras.getParcelable<Person>(Notification.EXTRA_CALL_PERSON)
            val personName = callPerson?.name?.toString()?.trim()
            if (!personName.isNullOrBlank()) return personName
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            val peopleList = extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
            val listedName = peopleList?.firstOrNull { !it.name.isNullOrBlank() }?.name?.toString()?.trim()
            if (!listedName.isNullOrBlank()) return listedName
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        if (!title.isNullOrBlank()) return title
        val bigTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim()
        if (!bigTitle.isNullOrBlank()) return bigTitle
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
        if (!convTitle.isNullOrBlank()) return convTitle
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        if (!subText.isNullOrBlank()) return subText
        return tickerText?.takeIf { it.isNotBlank() }
    }

    private fun extractSenderBodyAndTime(
        extras: Bundle,
        fallbackPostTime: Long,
    ): Triple<String, String, Long>? {
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val lastBundle = messages.lastOrNull() as? Bundle
            if (lastBundle != null) {
                val msgText = extractMessageBundleText(lastBundle)
                val msgSender = extractMessageSender(lastBundle)
                if (!msgText.isNullOrBlank()) {
                    val resolvedSender = when {
                        !conversationTitle.isNullOrBlank() && !msgSender.isNullOrBlank() &&
                            conversationTitle != msgSender -> "$msgSender en $conversationTitle"
                        !msgSender.isNullOrBlank() -> msgSender
                        !conversationTitle.isNullOrBlank() -> conversationTitle
                        !title.isNullOrBlank() -> title
                        else -> "WhatsApp"
                    }
                    val msgTime = lastBundle.getLong("time", 0L).takeIf { it > 0L } ?: fallbackPostTime
                    return Triple(resolvedSender, msgText, msgTime)
                }
            }
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        val lastLine = textLines?.lastOrNull()?.toString()?.trim()
        val body = (bigText ?: lastLine ?: text)?.trim()
        val resolvedTitle = (title ?: conversationTitle)?.trim()

        if (resolvedTitle.isNullOrBlank() || body.isNullOrBlank()) return null
        return Triple(resolvedTitle, body, fallbackPostTime)
    }

    private fun extractMessageBundleText(bundle: Bundle): String? {
        val msgText = bundle.getCharSequence("text")?.toString()?.trim()
        if (!msgText.isNullOrBlank()) return msgText
        val mimeType = bundle.getString("type")?.lowercase().orEmpty()
        return when {
            mimeType.contains("webp") -> "Sticker"
            mimeType.startsWith("image/gif") -> "GIF"
            mimeType.startsWith("image/") -> "Foto"
            mimeType.startsWith("video/") -> "Video"
            mimeType.startsWith("audio/") -> "Nota de voz"
            bundle.containsKey("uri") -> "Archivo multimedia"
            else -> null
        }
    }

    private fun extractMessageSender(bundle: Bundle): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            val person = bundle.getParcelable<Person>("sender_person")
            val name = person?.name?.toString()?.trim()
            if (!name.isNullOrBlank()) return name
        }
        return bundle.getCharSequence("sender")?.toString()?.trim()
    }

    internal fun cleanSender(raw: String): String {
        return raw
            .replace(Regex("""\(\d+\s+mensajes?\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\(\d+\s+messages?\)""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private val URL_REGEX = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

    private fun sanitizeForSpeech(text: String): String {
        val deduplicatedEmojis = collapseRepeatedEmojis(text)
        var cleaned = replaceUrlsForSpeech(deduplicatedEmojis)
            .replace("📷", "")
            .replace("🎥", "")
            .replace("📄", "")
            .replace("📍", "")
            .replace("👤", "")
            .replace("📊", "")
            .replace("📅", "")
            .replace("👾", "")
            .replace("💟", "")
            .replace("🏷️", "")
            .replace("🏷", "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val hasPhotoEmoji = text.contains("📷")
        val hasVideoEmoji = text.contains("🎥")
        val hasDocEmoji = text.contains("📄")
        val hasLocationEmoji = text.contains("📍")
        val hasContactEmoji = text.contains("👤")
        val hasPollEmoji = text.contains("📊")
        val hasEventEmoji = text.contains("📅")
        val hasGifEmoji = text.contains("👾")
        val hasStickerEmoji = text.contains("💟") || text.contains("🏷")

        cleaned = when {
            hasPhotoEmoji &&
                !cleaned.startsWith("foto", ignoreCase = true) &&
                !cleaned.startsWith("photo", ignoreCase = true) &&
                !cleaned.contains("envió una foto", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Foto" else "Foto: $cleaned"
            hasVideoEmoji &&
                !cleaned.startsWith("video", ignoreCase = true) &&
                !cleaned.contains("envió un video", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Video" else "Video: $cleaned"
            hasDocEmoji && !cleaned.startsWith("documento", ignoreCase = true) && !cleaned.startsWith("document", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Documento" else "Documento: $cleaned"
            hasLocationEmoji && !cleaned.startsWith("ubicación", ignoreCase = true) && !cleaned.startsWith("location", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Ubicación" else "Ubicación: $cleaned"
            hasContactEmoji && !cleaned.startsWith("contacto", ignoreCase = true) && !cleaned.startsWith("contact", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Contacto" else "Contacto: $cleaned"
            hasPollEmoji && !cleaned.startsWith("encuesta", ignoreCase = true) && !cleaned.startsWith("poll", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Encuesta" else "Encuesta: $cleaned"
            hasEventEmoji && !cleaned.startsWith("evento", ignoreCase = true) && !cleaned.startsWith("event", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Evento" else "Evento: $cleaned"
            hasGifEmoji &&
                !cleaned.startsWith("gif", ignoreCase = true) &&
                !cleaned.contains("envió un gif", ignoreCase = true) ->
                if (cleaned.isEmpty()) "GIF" else "GIF: $cleaned"
            hasStickerEmoji &&
                !cleaned.startsWith("sticker", ignoreCase = true) &&
                !cleaned.contains("envió un sticker", ignoreCase = true) ->
                if (cleaned.isEmpty()) "Sticker" else "Sticker: $cleaned"
            else -> cleaned
        }

        return cleaned.trim()
    }

    private fun collapseRepeatedEmojis(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        var prevCodePoint = -1
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isEmojiSymbol = Character.isSupplementaryCodePoint(cp) ||
                Character.getType(cp) == Character.OTHER_SYMBOL.toInt()
            if (isEmojiSymbol && cp == prevCodePoint) {
                i += charCount
                continue
            }
            sb.appendCodePoint(cp)
            prevCodePoint = if (cp == 0xFE0F) prevCodePoint else cp
            i += charCount
        }
        return sb.toString()
    }

    private fun replaceUrlsForSpeech(text: String): String {
        return URL_REGEX.replace(text) { match ->
            val rawUrl = match.value.trimEnd('.', ',', ';', ')', ']')
            val lower = rawUrl.lowercase()
            val host = lower
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .removePrefix("m.")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')

            val siteLabel = when {
                host.contains("youtube.com") || host == "youtu.be" -> "YouTube"
                host.contains("instagram.com") -> "Instagram"
                host.contains("tiktok.com") -> "TikTok"
                host.contains("facebook.com") || host == "fb.watch" -> "Facebook"
                host == "x.com" || host.contains("twitter.com") -> "X"
                host.contains("maps.app.goo.gl") || host.contains("maps.google.") -> "Google Maps"
                host.contains("spotify.com") || host == "spotify.link" -> "Spotify"
                host == "wa.me" || host.contains("whatsapp.com") -> "WhatsApp"
                host.isNotBlank() -> host
                else -> ""
            }

            if (siteLabel.isNotBlank()) " enlace de $siteLabel " else " enlace "
        }
    }
}

class NotificationDeduplicator(private val ttlMs: Long = 8_000L) {
    private val recent = LinkedHashMap<String, Long>(64, 0.75f, true)

    @Synchronized
    fun shouldProcess(key: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val iterator = recent.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value > ttlMs) {
                iterator.remove()
            }
        }
        if (recent.containsKey(key)) return false
        recent[key] = nowMs
        if (recent.size > 50) {
            val oldest = recent.entries.firstOrNull()?.key
            if (oldest != null) recent.remove(oldest)
        }
        return true
    }
}
