package com.example.audio

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.example.service.WhatsAppNotificationParser

object WhatsAppForegroundMonitor {

    private const val EVENT_ACTIVITY_RESUMED = 1 // UsageEvents.Event.ACTIVITY_RESUMED / MOVE_TO_FOREGROUND

    fun hasUsageStatsAccess(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /**
     * Checks whether any WhatsApp or WhatsApp Business screen moved to the foreground
     * at or after [sinceWallTimeMs]. Intended to be called ONLY while reading/waiting
     * for a WhatsApp message so idle battery usage stays at zero.
     */
    fun wasWhatsAppOpenedSince(context: Context, sinceWallTimeMs: Long): Boolean {
        if (!hasUsageStatsAccess(context)) return false
        return runCatching {
            val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return false
            val nowMs = System.currentTimeMillis()
            val queryStartMs = (sinceWallTimeMs - 1_000L).coerceAtLeast(0L)
            if (nowMs <= queryStartMs) return false

            val events = usageManager.queryEvents(queryStartMs, nowMs) ?: return false
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (isWhatsAppForegroundEvent(
                        packageName = event.packageName,
                        eventType = event.eventType,
                        eventTimestampMs = event.timeStamp,
                        sinceWallTimeMs = sinceWallTimeMs,
                    )
                ) {
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }

    internal fun isWhatsAppForegroundEvent(
        packageName: String?,
        eventType: Int,
        eventTimestampMs: Long,
        sinceWallTimeMs: Long,
    ): Boolean {
        if (packageName == null || packageName !in WhatsAppNotificationParser.SUPPORTED_PACKAGES) {
            return false
        }
        if (eventType != EVENT_ACTIVITY_RESUMED) {
            return false
        }
        return eventTimestampMs >= sinceWallTimeMs
    }

    fun buildUsageAccessSettingsIntent(context: Context): Intent {
        val packageIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        return if (packageIntent.resolveActivity(context.packageManager) != null) {
            packageIntent
        } else {
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
    }
}
