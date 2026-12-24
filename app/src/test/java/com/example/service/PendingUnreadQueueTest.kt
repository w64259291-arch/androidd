package com.example.service

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingUnreadQueueTest {

    @Test
    fun `keeps unread notifications and removes read ones when notification removed`() {
        val queue = PendingUnreadQueue()
        val msg1 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Ana", "Hola", 1_000L)!!
        val msg2 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Luis", "Voy tarde", 2_000L)!!

        queue.enqueueIfUnread("key_ana", msg1, 1_000L)
        queue.enqueueIfUnread("key_luis", msg2, 2_000L)
        assertEquals(2, queue.size())

        // User opened Ana's chat before connecting Bluetooth
        queue.removeForNotificationKey("key_ana")
        val drained = queue.drainStillActive(setOf("key_luis"))

        assertEquals(1, drained.size)
        assertEquals("Luis", drained.first().parsed.sender)
        assertEquals(0, queue.size())
    }

    @Test
    fun `drain filters out notifications no longer active in system shade`() {
        val queue = PendingUnreadQueue()
        val msg1 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Carlos", "🎤 Mensaje de voz (0:12)", 1_000L)!!
        val msg2 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Sofía", "Listo", 2_000L)!!

        queue.enqueueIfUnread("key_carlos", msg1, 1_000L)
        queue.enqueueIfUnread("key_sofia", msg2, 2_000L)

        // Only Sofía's notification is still unread in activeNotifications
        val drained = queue.drainStillActive(setOf("key_sofia"))
        assertEquals(1, drained.size)
        assertEquals("Sofía", drained.first().parsed.sender)
    }

    @Test
    fun `tracks handled notification signatures and removed notifications`() {
        val queue = PendingUnreadQueue()
        val msg = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Mama Real", "🎤 Envió un mensaje de voz. (0:40)", 5_000L)!!

        queue.enqueueIfUnread("key_mama", msg, 5_000L)
        org.junit.Assert.assertFalse(queue.isNotificationHandled("key_mama", 5_000L))
        org.junit.Assert.assertFalse(queue.isMessageHandled(msg.dedupKey))

        queue.markHandled("key_mama", 5_000L, msg.dedupKey)
        org.junit.Assert.assertTrue(queue.isNotificationHandled("key_mama", 5_000L))
        org.junit.Assert.assertTrue(queue.isMessageHandled(msg.dedupKey))

        queue.enqueueIfUnread("key_other", msg, 6_000L)
        queue.removeForNotificationKey("key_other")
        assertEquals(1, queue.size())

        val allDrained = queue.drainAllPending(nowMs = 10_000L)
        assertEquals(1, allDrained.size)
        assertEquals("Mama Real", allDrained.first().parsed.sender)
        assertEquals(0, queue.size())
    }

    @Test
    fun `tracks claimed voice note identifiers without duplicating`() {
        val queue = PendingUnreadQueue()
        val id1 = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202649/PTT-01.opus"
        val id2 = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202649/PTT-02.opus"

        queue.markVoiceNoteClaimed(id1)
        queue.markVoiceNoteClaimed(id2)
        queue.markVoiceNoteClaimed(id1)

        val claimed = queue.claimedVoiceNotesSnapshot()
        assertEquals(2, claimed.size)
        org.junit.Assert.assertTrue(claimed.contains(id1))
        org.junit.Assert.assertTrue(claimed.contains(id2))
    }

    @Test
    fun `paused queue keeps still active messages by key or sender even when sbn key regroups`() {
        val queue = PendingUnreadQueue()
        val meta1 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Meta AI", "Listo, te escribo en 3 segundos.", 1_000L)!!
        val meta2 = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Meta AI", "¡Boom! Ya estoy aquí", 4_000L)!!
        val oldChat = WhatsAppNotificationParser.parseRaw("com.whatsapp", "Fresa", "Hola", 2_000L)!!

        queue.enqueuePausedIfUnread("old_key_meta", meta1, 1_000L)
        queue.enqueuePausedIfUnread("new_key_meta", meta2, 4_000L)
        queue.enqueuePausedIfUnread("key_fresa", oldChat, 2_000L)

        // Suppose WhatsApp regrouped Meta AI into a new sbn key, and user already opened Fresa
        val drained = queue.drainStillActivePaused(
            activeKeys = setOf("regrouped_key_meta"),
            activeSenderKeys = setOf("com.whatsapp|Meta AI"),
        )

        assertEquals(2, drained.size)
        assertEquals("Listo, te escribo en 3 segundos.", drained[0].parsed.rawText)
        assertEquals("¡Boom! Ya estoy aquí", drained[1].parsed.rawText)

        queue.enqueuePausedIfUnread("k1", meta1, nowMsTest)
        queue.enqueuePausedIfUnread("k2", meta2, nowMsTest + 1_000L)
        org.junit.Assert.assertTrue(queue.hasPausedDedup(meta1.dedupKey))
        val allPaused = queue.drainAllPaused(nowMs = nowMsTest + 5_000L)
        assertEquals(2, allPaused.size)
        org.junit.Assert.assertFalse(queue.hasPausedDedup(meta1.dedupKey))
    }

    private companion object {
        const val nowMsTest = 1_000_000L
    }
}
