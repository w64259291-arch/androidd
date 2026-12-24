package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.OidoBtApplication
import com.example.data.EventOutcome
import com.example.data.MessageKind
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object AutoShutdownScheduler {

    const val ACTION_AUTO_SHUTDOWN = "com.example.action.AUTO_SHUTDOWN_1AM"
    const val SHUTDOWN_HOUR = 1
    const val SHUTDOWN_MINUTE = 0
    private const val WINDOW_MINUTES = 5
    private const val REQUEST_CODE = 4201
    private const val PREFS_NAME = "android_auto_shutdown"
    private const val KEY_LAST_SHUTDOWN_DATE = "last_shutdown_date"

    fun computeNextShutdownTimeMs(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, SHUTDOWN_HOUR)
            set(Calendar.MINUTE, SHUTDOWN_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    fun isShutdownWindowNow(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Boolean {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
        }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        return hour == SHUTDOWN_HOUR && minute in SHUTDOWN_MINUTE until (SHUTDOWN_MINUTE + WINDOW_MINUTES)
    }

    internal fun formatDateKey(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerMs = computeNextShutdownTimeMs()
        val pi = buildPendingIntent(context)
        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }.onFailure {
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context)
        runCatching { alarmManager.cancel(pi) }
    }

    suspend fun performShutdownIfDue(
        context: Context,
        forceFromAlarm: Boolean,
    ): Boolean {
        val app = context.applicationContext as? OidoBtApplication ?: return false
        val settings = app.container.preferencesRepository.getCurrentSettings()
        if (!settings.serviceEnabled) {
            cancel(context)
            return false
        }

        val todayKey = formatDateKey()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!forceFromAlarm && prefs.getString(KEY_LAST_SHUTDOWN_DATE, null) == todayKey) {
            return false
        }
        prefs.edit().putString(KEY_LAST_SHUTDOWN_DATE, todayKey).apply()

        app.container.preferencesRepository.setServiceEnabled(false)
        app.container.playbackManager.stopCurrentPlayback()
        app.container.pendingUnreadQueue.clear()
        app.container.pendingUnreadQueue.clearPaused()
        app.container.activityLogStore.setPendingCount(0)
        app.container.activityLogStore.setPendingCountdownSec(0)
        app.container.activityLogStore.addEvent(
            sender = "Sistema",
            preview = "Apagado automático programado (1:00 AM)",
            kind = MessageKind.TEST,
            outcome = EventOutcome.SKIPPED_DISABLED,
            detail = "Programado diario",
        )
        cancel(context)
        OidoBtKeepAliveService.sync(context, serviceEnabled = false)
        return true
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, BootCompletedReceiver::class.java).apply {
            action = ACTION_AUTO_SHUTDOWN
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
