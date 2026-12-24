package com.example.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageReadStopPolicyTest {

    @Test
    fun reasonClassification_matchesClickAndAppCancelOnly() {
        assertTrue(MessageReadStopPolicy.shouldStopImmediately(MessageReadStopPolicy.REASON_CLICK))
        assertFalse(MessageReadStopPolicy.shouldStopImmediately(MessageReadStopPolicy.REASON_APP_CANCEL))
        assertTrue(MessageReadStopPolicy.shouldStopAfterRecheck(MessageReadStopPolicy.REASON_APP_CANCEL))
        assertTrue(MessageReadStopPolicy.shouldStopAfterRecheck(MessageReadStopPolicy.REASON_APP_CANCEL_ALL))
        assertFalse(MessageReadStopPolicy.shouldStopImmediately(2)) // REASON_CANCEL (swipe)
        assertFalse(MessageReadStopPolicy.shouldStopAfterRecheck(2)) // REASON_CANCEL (swipe)
    }

    @Test
    fun shouldCancelTask_stopsOnlyExactMatchingNotificationKey() {
        val chatAKey = "0|com.whatsapp|1|mama@s.whatsapp.net|1000"
        val chatBKey = "0|com.whatsapp|1|carlos@s.whatsapp.net|1000"

        assertTrue(
            MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = chatAKey,
                taskEnqueuedAtNanos = 100L,
                removedNotificationKey = chatAKey,
                cancelledAtNanos = 200L,
            ),
        )
        assertFalse(
            MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = chatAKey,
                taskEnqueuedAtNanos = 100L,
                removedNotificationKey = chatBKey,
                cancelledAtNanos = 200L,
            ),
        )
    }

    @Test
    fun shouldCancelTask_allowsNewerMessageFromSameChatAfterPriorRead() {
        val chatKey = "0|com.whatsapp|1|mama@s.whatsapp.net|1000"

        assertFalse(
            MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = chatKey,
                taskEnqueuedAtNanos = 500L,
                removedNotificationKey = chatKey,
                cancelledAtNanos = 200L,
            ),
        )
    }

    @Test
    fun shouldCancelTask_ignoresBlankKeys() {
        assertFalse(
            MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = null,
                taskEnqueuedAtNanos = 100L,
                removedNotificationKey = "0|com.whatsapp|1|x|1",
                cancelledAtNanos = 200L,
            ),
        )
        assertFalse(
            MessageReadStopPolicy.shouldCancelTask(
                taskNotificationKey = "0|com.whatsapp|1|x|1",
                taskEnqueuedAtNanos = 100L,
                removedNotificationKey = "",
                cancelledAtNanos = 200L,
            ),
        )
    }
}
