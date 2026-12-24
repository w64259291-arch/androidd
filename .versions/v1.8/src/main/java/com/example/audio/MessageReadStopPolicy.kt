package com.example.audio

/**
 * Pure policy helpers deciding whether a removed WhatsApp notification should stop
 * the currently playing or queued message/voice-note announcement.
 */
object MessageReadStopPolicy {

    // Mirrors android.service.notification.NotificationListenerService constants
    const val REASON_CLICK = 1
    const val REASON_APP_CANCEL = 8
    const val REASON_APP_CANCEL_ALL = 9

    fun shouldStopImmediately(reason: Int): Boolean {
        return reason == REASON_CLICK
    }

    fun shouldStopAfterRecheck(reason: Int): Boolean {
        return reason == REASON_APP_CANCEL || reason == REASON_APP_CANCEL_ALL
    }

    /**
     * Returns true ONLY when the removed notification belongs exclusively to the
     * active message (exact key match) and the message was enqueued before the removal.
     */
    fun shouldCancelTask(
        taskNotificationKey: String?,
        taskEnqueuedAtNanos: Long,
        removedNotificationKey: String?,
        cancelledAtNanos: Long,
    ): Boolean {
        if (taskNotificationKey.isNullOrBlank() || removedNotificationKey.isNullOrBlank()) {
            return false
        }
        return taskNotificationKey == removedNotificationKey &&
            taskEnqueuedAtNanos <= cancelledAtNanos
    }
}
