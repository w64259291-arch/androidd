package com.example.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AutoShutdownSchedulerTest {

    private val tz = TimeZone.getTimeZone("America/Bogota")

    private fun timeOf(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `schedules today 1 AM when current time is before 1 AM`() {
        val now = timeOf(2026, Calendar.DECEMBER, 18, 0, 30)
        val expected = timeOf(2026, Calendar.DECEMBER, 18, 1, 0)
        assertEquals(expected, AutoShutdownScheduler.computeNextShutdownTimeMs(now, tz))
    }

    @Test
    fun `schedules tomorrow 1 AM when current time is at or after 1 AM`() {
        val atOneAm = timeOf(2026, Calendar.DECEMBER, 18, 1, 0)
        val evening = timeOf(2026, Calendar.DECEMBER, 18, 22, 15)
        val expected = timeOf(2026, Calendar.DECEMBER, 19, 1, 0)

        assertEquals(expected, AutoShutdownScheduler.computeNextShutdownTimeMs(atOneAm, tz))
        assertEquals(expected, AutoShutdownScheduler.computeNextShutdownTimeMs(evening, tz))
    }

    @Test
    fun `recognizes 1 AM shutdown window accurately`() {
        assertTrue(AutoShutdownScheduler.isShutdownWindowNow(timeOf(2026, Calendar.DECEMBER, 18, 1, 0), tz))
        assertTrue(AutoShutdownScheduler.isShutdownWindowNow(timeOf(2026, Calendar.DECEMBER, 18, 1, 4), tz))
        assertFalse(AutoShutdownScheduler.isShutdownWindowNow(timeOf(2026, Calendar.DECEMBER, 18, 0, 59), tz))
        assertFalse(AutoShutdownScheduler.isShutdownWindowNow(timeOf(2026, Calendar.DECEMBER, 18, 1, 5), tz))
        assertFalse(AutoShutdownScheduler.isShutdownWindowNow(timeOf(2026, Calendar.DECEMBER, 18, 13, 0), tz))
    }

    @Test
    fun `formats daily guard key consistently`() {
        val key = AutoShutdownScheduler.formatDateKey(timeOf(2026, Calendar.DECEMBER, 18, 1, 2), tz)
        assertEquals("2026-12-18", key)
    }
}
