package com.example.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppForegroundMonitorTest {

    @Test
    fun isWhatsAppForegroundEvent_matchesWhatsAppAndBusinessAfterStart() {
        assertTrue(
            WhatsAppForegroundMonitor.isWhatsAppForegroundEvent(
                packageName = "com.whatsapp",
                eventType = 1,
                eventTimestampMs = 2_000L,
                sinceWallTimeMs = 1_500L,
            ),
        )
        assertTrue(
            WhatsAppForegroundMonitor.isWhatsAppForegroundEvent(
                packageName = "com.whatsapp.w4b",
                eventType = 1,
                eventTimestampMs = 1_500L,
                sinceWallTimeMs = 1_500L,
            ),
        )
    }

    @Test
    fun isWhatsAppForegroundEvent_ignoresOtherAppsOldEventsAndNonResumeEvents() {
        assertFalse(
            WhatsAppForegroundMonitor.isWhatsAppForegroundEvent(
                packageName = "com.android.chrome",
                eventType = 1,
                eventTimestampMs = 2_000L,
                sinceWallTimeMs = 1_500L,
            ),
        )
        assertFalse(
            WhatsAppForegroundMonitor.isWhatsAppForegroundEvent(
                packageName = "com.whatsapp",
                eventType = 1,
                eventTimestampMs = 1_499L,
                sinceWallTimeMs = 1_500L,
            ),
        )
        assertFalse(
            WhatsAppForegroundMonitor.isWhatsAppForegroundEvent(
                packageName = "com.whatsapp",
                eventType = 2, // ACTIVITY_PAUSED
                eventTimestampMs = 2_000L,
                sinceWallTimeMs = 1_500L,
            ),
        )
    }
}
