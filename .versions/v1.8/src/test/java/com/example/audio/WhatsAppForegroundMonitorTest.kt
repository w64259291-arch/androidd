package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsAppForegroundMonitorTest {

    @Test
    fun resolveForeground_returnsTrueWhenWhatsAppWasAlreadyOpen() {
        val events = listOf(
            ForegroundEventSample("com.sec.android.app.launcher", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 1_000L),
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 2_000L),
            // Switching between two activities inside WhatsApp
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_PAUSED, 5_000L),
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 5_030L),
        )
        assertEquals(true, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(events))
    }

    @Test
    fun resolveForeground_returnsTrueForWhatsAppBusiness() {
        val events = listOf(
            ForegroundEventSample("com.whatsapp.w4b", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 3_000L),
        )
        assertEquals(true, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(events))
    }

    @Test
    fun resolveForeground_returnsFalseWhenUserLeftWhatsAppForAnotherApp() {
        val events = listOf(
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 1_000L),
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_STOPPED, 4_000L),
            ForegroundEventSample("com.android.chrome", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 4_050L),
        )
        assertEquals(false, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(events))
    }

    @Test
    fun resolveForeground_returnsFalseWhenScreenTurnsOffOrLocks() {
        val events = listOf(
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 1_000L),
            ForegroundEventSample("android", WhatsAppForegroundMonitor.EVENT_SCREEN_NON_INTERACTIVE, 3_000L),
        )
        assertEquals(false, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(events))

        val lockedEvents = listOf(
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 1_000L),
            ForegroundEventSample("android", WhatsAppForegroundMonitor.EVENT_KEYGUARD_SHOWN, 3_000L),
        )
        assertEquals(false, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(lockedEvents))
    }

    @Test
    fun resolveForeground_returnsFalseWhenWhatsAppStoppedWithNoNewerResume() {
        val events = listOf(
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_RESUMED, 1_000L),
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_STOPPED, 2_000L),
        )
        assertEquals(false, WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(events))
    }

    @Test
    fun resolveForeground_returnsNullWhenNoResumeEventsExist() {
        assertNull(WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(emptyList()))
        val onlyStops = listOf(
            ForegroundEventSample("com.whatsapp", WhatsAppForegroundMonitor.EVENT_ACTIVITY_STOPPED, 2_000L),
        )
        assertNull(WhatsAppForegroundMonitor.resolveWhatsAppForegroundFromEvents(onlyStops))
    }
}
