package com.example.service

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class PendingUnreadItem(
    val sbnKey: String,
    val parsed: ParsedWhatsAppMessage,
    val arrivedAtMs: Long,
)

class PendingUnreadQueue(
    context: Context? = null,
    private val maxItems: Int = 30,
) {
    private val items = mutableListOf<PendingUnreadItem>()
    private val pausedItems = mutableListOf<PendingUnreadItem>()
    private val handledSignatures = LinkedHashSet<String>()
    private val handledDedupKeys = LinkedHashSet<String>()
    private val claimedVoiceNoteIds = LinkedHashSet<String>()
    private val prefs: SharedPreferences? = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        prefs?.let { p ->
            loadOrderedList(p, KEY_HANDLED_SIGNATURES_JSON, KEY_HANDLED_SIGNATURES, handledSignatures)
            loadOrderedList(p, KEY_HANDLED_DEDUPS_JSON, KEY_HANDLED_DEDUPS, handledDedupKeys)
            loadOrderedList(p, KEY_CLAIMED_VOICE_NOTES_JSON, KEY_CLAIMED_VOICE_NOTES, claimedVoiceNoteIds)
            loadItemsFromPrefs(p, KEY_PENDING_ITEMS_JSON, items)
            loadItemsFromPrefs(p, KEY_PAUSED_ITEMS_JSON, pausedItems)
        }
    }

    @Synchronized
    fun enqueueIfUnread(
        sbnKey: String,
        parsed: ParsedWhatsAppMessage,
        arrivedAtMs: Long,
    ) {
        if (sbnKey.isBlank()) return
        if (parsed is ParsedWhatsAppMessage.IncomingCall) return
        if (items.any { it.parsed.dedupKey == parsed.dedupKey }) return
        items.add(PendingUnreadItem(sbnKey = sbnKey, parsed = parsed, arrivedAtMs = arrivedAtMs))
        if (items.size > maxItems) {
            items.removeAt(0)
        }
        saveItemsToPrefs(KEY_PENDING_ITEMS_JSON, items)
    }

    @Synchronized
    fun enqueuePausedIfUnread(
        sbnKey: String,
        parsed: ParsedWhatsAppMessage,
        arrivedAtMs: Long,
    ) {
        if (sbnKey.isBlank()) return
        if (parsed is ParsedWhatsAppMessage.IncomingCall) return
        if (pausedItems.any { it.parsed.dedupKey == parsed.dedupKey }) return
        pausedItems.add(PendingUnreadItem(sbnKey = sbnKey, parsed = parsed, arrivedAtMs = arrivedAtMs))
        if (pausedItems.size > maxItems) {
            pausedItems.removeAt(0)
        }
        saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
    }

    @Synchronized
    fun removePausedForKey(sbnKey: String) {
        if (sbnKey.isBlank()) return
        if (pausedItems.removeAll { it.sbnKey == sbnKey }) {
            saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
        }
    }

    @Synchronized
    fun removePausedForSender(packageName: String, sender: String) {
        if (packageName.isBlank() || sender.isBlank()) return
        if (pausedItems.removeAll { it.parsed.packageName == packageName && it.parsed.sender == sender }) {
            saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
        }
    }

    @Synchronized
    fun clearPaused() {
        pausedItems.clear()
        saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
    }

    @Synchronized
    fun hasPausedDedup(dedupKey: String): Boolean {
        return dedupKey.isNotBlank() && pausedItems.any { it.parsed.dedupKey == dedupKey }
    }

    @Synchronized
    fun drainAllPaused(nowMs: Long = System.currentTimeMillis()): List<PendingUnreadItem> {
        val recentCutoff = nowMs - MAX_PAUSED_FALLBACK_AGE_MS
        val result = pausedItems.filter { it.arrivedAtMs >= recentCutoff }
        pausedItems.clear()
        saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
        return result
    }

    @Synchronized
    fun drainStillActivePaused(
        activeKeys: Set<String>?,
        activeSenderKeys: Set<String>?,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PendingUnreadItem> {
        val recentCutoff = nowMs - MAX_PAUSED_FALLBACK_AGE_MS
        val result = if (activeKeys == null) {
            pausedItems.filter { it.arrivedAtMs >= recentCutoff }
        } else {
            pausedItems.filter { item ->
                val senderKey = "${item.parsed.packageName}|${item.parsed.sender}"
                item.sbnKey in activeKeys || (activeSenderKeys != null && senderKey in activeSenderKeys)
            }
        }
        pausedItems.clear()
        saveItemsToPrefs(KEY_PAUSED_ITEMS_JSON, pausedItems)
        return result
    }

    @Synchronized
    fun removeForNotificationKey(sbnKey: String) {
        if (sbnKey.isBlank()) return
        if (items.removeAll { it.sbnKey == sbnKey }) {
            saveItemsToPrefs(KEY_PENDING_ITEMS_JSON, items)
        }
    }

    @Synchronized
    fun markHandled(sbnKey: String, postTime: Long, dedupKey: String) {
        if (sbnKey.isNotBlank() && postTime > 0L) {
            addSignature("$sbnKey|$postTime")
        }
        if (dedupKey.isNotBlank()) {
            addDedup(dedupKey)
        }
    }

    @Synchronized
    fun isNotificationHandled(sbnKey: String, postTime: Long): Boolean {
        if (sbnKey.isBlank() || postTime <= 0L) return false
        return handledSignatures.contains("$sbnKey|$postTime")
    }

    @Synchronized
    fun isMessageHandled(dedupKey: String): Boolean {
        return dedupKey.isNotBlank() && handledDedupKeys.contains(dedupKey)
    }

    @Synchronized
    fun markVoiceNoteClaimed(identifier: String) {
        if (identifier.isBlank()) return
        claimedVoiceNoteIds.remove(identifier)
        claimedVoiceNoteIds.add(identifier)
        while (claimedVoiceNoteIds.size > MAX_PERSISTED_HANDLED) {
            val oldest = claimedVoiceNoteIds.firstOrNull() ?: break
            claimedVoiceNoteIds.remove(oldest)
        }
        saveOrderedList(KEY_CLAIMED_VOICE_NOTES_JSON, claimedVoiceNoteIds)
    }

    @Synchronized
    fun claimedVoiceNotesSnapshot(): Set<String> = claimedVoiceNoteIds.toSet()

    /**
     * Drains all queued items regardless of whether the WhatsApp notification icon
     * is still visible in Android's status bar (since opening WhatsApp for any chat
     * clears all status-bar icons even for other unread chats).
     */
    @Synchronized
    fun drainAllPending(nowMs: Long = System.currentTimeMillis()): List<PendingUnreadItem> {
        val result = items.filter { (nowMs - it.arrivedAtMs) <= MAX_PENDING_AGE_MS }
        items.clear()
        saveItemsToPrefs(KEY_PENDING_ITEMS_JSON, items)
        return result
    }

    @Synchronized
    fun drainStillActive(activeKeys: Set<String>?): List<PendingUnreadItem> {
        val result = if (activeKeys == null) {
            items.toList()
        } else {
            items.filter { it.sbnKey in activeKeys }
        }
        items.clear()
        saveItemsToPrefs(KEY_PENDING_ITEMS_JSON, items)
        return result
    }

    @Synchronized
    fun size(): Int = items.size

    @Synchronized
    fun clear() {
        items.clear()
        saveItemsToPrefs(KEY_PENDING_ITEMS_JSON, items)
    }

    private fun saveItemsToPrefs(prefsKey: String, sourceList: List<PendingUnreadItem>) {
        val p = prefs ?: return
        runCatching {
            val arr = JSONArray()
            sourceList.forEach { item ->
                val obj = JSONObject().apply {
                    put("sbnKey", item.sbnKey)
                    put("arrivedAtMs", item.arrivedAtMs)
                    put("pkg", item.parsed.packageName)
                    put("sender", item.parsed.sender)
                    put("rawText", item.parsed.rawText)
                    put("dedupKey", item.parsed.dedupKey)
                    when (val msg = item.parsed) {
                        is ParsedWhatsAppMessage.TextMessage -> {
                            put("kind", "TEXT")
                            put("body", msg.body)
                        }
                        is ParsedWhatsAppMessage.VoiceNote -> {
                            put("kind", "VOICE_NOTE")
                            put("durationText", msg.durationText ?: "")
                        }
                        is ParsedWhatsAppMessage.IncomingCall -> Unit
                    }
                }
                arr.put(obj)
            }
            p.edit().putString(prefsKey, arr.toString()).apply()
        }
    }

    private fun loadItemsFromPrefs(
        p: SharedPreferences,
        prefsKey: String,
        targetList: MutableList<PendingUnreadItem>,
    ) {
        val raw = p.getString(prefsKey, null) ?: return
        val now = System.currentTimeMillis()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val arrivedAtMs = obj.optLong("arrivedAtMs", 0L)
                if (arrivedAtMs <= 0L || (now - arrivedAtMs) > MAX_PENDING_AGE_MS) continue
                val sbnKey = obj.optString("sbnKey", "")
                val pkg = obj.optString("pkg", "com.whatsapp")
                val sender = obj.optString("sender", "")
                val rawText = obj.optString("rawText", "")
                val dedupKey = obj.optString("dedupKey", "")
                if (sbnKey.isBlank() || sender.isBlank() || dedupKey.isBlank()) continue
                val kind = obj.optString("kind", "TEXT")
                val parsed: ParsedWhatsAppMessage = if (kind == "VOICE_NOTE") {
                    val dur = obj.optString("durationText", "").takeIf { it.isNotBlank() }
                    ParsedWhatsAppMessage.VoiceNote(
                        packageName = pkg,
                        sender = sender,
                        durationText = dur,
                        rawText = rawText,
                        dedupKey = dedupKey,
                    )
                } else {
                    val body = obj.optString("body", rawText)
                    ParsedWhatsAppMessage.TextMessage(
                        packageName = pkg,
                        sender = sender,
                        body = body,
                        rawText = rawText,
                        dedupKey = dedupKey,
                    )
                }
                if (targetList.none { it.parsed.dedupKey == dedupKey }) {
                    targetList.add(PendingUnreadItem(sbnKey = sbnKey, parsed = parsed, arrivedAtMs = arrivedAtMs))
                }
            }
        }
    }

    private fun addSignature(sig: String) {
        handledSignatures.remove(sig)
        handledSignatures.add(sig)
        while (handledSignatures.size > MAX_PERSISTED_HANDLED) {
            val oldest = handledSignatures.firstOrNull() ?: break
            handledSignatures.remove(oldest)
        }
        saveOrderedList(KEY_HANDLED_SIGNATURES_JSON, handledSignatures)
    }

    private fun addDedup(key: String) {
        handledDedupKeys.remove(key)
        handledDedupKeys.add(key)
        while (handledDedupKeys.size > MAX_PERSISTED_HANDLED) {
            val oldest = handledDedupKeys.firstOrNull() ?: break
            handledDedupKeys.remove(oldest)
        }
        saveOrderedList(KEY_HANDLED_DEDUPS_JSON, handledDedupKeys)
    }

    private fun saveOrderedList(jsonKey: String, source: Collection<String>) {
        val p = prefs ?: return
        val arr = JSONArray()
        source.forEach { arr.put(it) }
        p.edit().putString(jsonKey, arr.toString()).apply()
    }

    private fun loadOrderedList(
        p: SharedPreferences,
        jsonKey: String,
        legacySetKey: String,
        target: LinkedHashSet<String>,
    ) {
        val rawJson = p.getString(jsonKey, null)
        if (!rawJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i, "")
                    if (value.isNotBlank()) target.add(value)
                }
            }
            return
        }
        p.getStringSet(legacySetKey, emptySet())?.forEach {
            if (it.isNotBlank()) target.add(it)
        }
    }

    companion object {
        private const val PREFS_NAME = "android_handled_notifs"
        private const val KEY_HANDLED_SIGNATURES = "handled_signatures"
        private const val KEY_HANDLED_DEDUPS = "handled_dedups"
        private const val KEY_CLAIMED_VOICE_NOTES = "claimed_voice_notes"
        private const val KEY_HANDLED_SIGNATURES_JSON = "handled_signatures_json"
        private const val KEY_HANDLED_DEDUPS_JSON = "handled_dedups_json"
        private const val KEY_CLAIMED_VOICE_NOTES_JSON = "claimed_voice_notes_json"
        private const val KEY_PENDING_ITEMS_JSON = "pending_items_json"
        private const val KEY_PAUSED_ITEMS_JSON = "paused_items_json"
        private const val MAX_PERSISTED_HANDLED = 400
        private const val MAX_PENDING_AGE_MS = 24 * 3_600_000L
        private const val MAX_PAUSED_FALLBACK_AGE_MS = 30 * 60_000L
    }
}
