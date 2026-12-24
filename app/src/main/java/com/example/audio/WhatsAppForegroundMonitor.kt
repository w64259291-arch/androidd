package com.example.audio

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.example.service.WhatsAppNotificationParser

data class ForegroundEventSample(
    val packageName: String?,
    val eventType: Int,
    val timeStampMs: Long,
)

object WhatsAppForegroundMonitor {

    // Mirrors android.app.usage.UsageEvents.Event constants
    internal const val EVENT_ACTIVITY_RESUMED = 1 // MOVE_TO_FOREGROUND
    internal const val EVENT_ACTIVITY_PAUSED = 2 // MOVE_TO_BACKGROUND
    internal const val EVENT_SCREEN_NON_INTERACTIVE = 16
    internal const val EVENT_KEYGUARD_SHOWN = 18
    internal const val EVENT_ACTIVITY_STOPPED = 23

    private const val EVENT_LOOKBACK_MS = 2L * 60L * 60L * 1000L // 2 hours
    private const val USAGE_STATS_FALLBACK_WINDOW_MS = 24L * 60L * 60L * 1000L // 24 hours
    private const val USAGE_STATS_MAX_STALE_MS = 5L * 60L * 1000L // 5 minutes
    private const val PACKAGE_USAGE_STATS_PERM = "android.permission.PACKAGE_USAGE_STATS"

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
            when (mode) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_DEFAULT ->
                    context.checkCallingOrSelfPermission(PACKAGE_USAGE_STATS_PERM) ==
                        PackageManager.PERMISSION_GRANTED
                else -> false
            }
        }.getOrDefault(false)
    }

    /**
     * Returns true if the screen is ON & unlocked AND WhatsApp (or WhatsApp Business)
     * is currently the foreground app — whether it was ALREADY open before the message
     * arrived OR opened while the message is playing/waiting.
     */
    fun isWhatsAppCurrentlyInForeground(context: Context): Boolean {
        if (!hasUsageStatsAccess(context)) return false
        if (!isScreenInteractiveAndUnlocked(context)) return false
        return runCatching {
            val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return false
            val nowMs = System.currentTimeMillis()
            val queryStartMs = (nowMs - EVENT_LOOKBACK_MS).coerceAtLeast(0L)

            val samples = mutableListOf<ForegroundEventSample>()
            val events = usageManager.queryEvents(queryStartMs, nowMs + 1_000L)
            if (events != null) {
                val event = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    val type = event.eventType
                    if (type == EVENT_ACTIVITY_RESUMED ||
                        type == EVENT_ACTIVITY_PAUSED ||
                        type == EVENT_ACTIVITY_STOPPED ||
                        type == EVENT_SCREEN_NON_INTERACTIVE ||
                        type == EVENT_KEYGUARD_SHOWN
                    ) {
                        samples.add(
                            ForegroundEventSample(
                                packageName = event.packageName,
                                eventType = type,
                                timeStampMs = event.timeStamp,
                            ),
                        )
                    }
                }
            }

            val fromEvents = resolveWhatsAppForegroundFromEvents(samples)
            if (fromEvents != null) return fromEvents

            // Fallback when the user has stayed in the same app longer than the event lookback
            val stats = usageManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                (nowMs - USAGE_STATS_FALLBACK_WINDOW_MS).coerceAtLeast(0L),
                nowMs + 1_000L,
            ) ?: return false
            val latest = stats.maxByOrNull { it.lastTimeUsed } ?: return false
            latest.packageName in WhatsAppNotificationParser.SUPPORTED_PACKAGES &&
                (nowMs - latest.lastTimeUsed) <= USAGE_STATS_MAX_STALE_MS
        }.getOrDefault(false)
    }

    /**
     * Pure evaluator returning:
     * - true if the most recent foreground state is WhatsApp/WhatsApp Business
     * - false if another app, screen-off, lockscreen, or WhatsApp stop is newer
     * - null if no relevant resume event exists in [events]
     */
    internal fun resolveWhatsAppForegroundFromEvents(
        events: List<ForegroundEventSample>,
    ): Boolean? {
        if (events.isEmpty()) return null
        val sorted = events.sortedBy { it.timeStampMs }

        var lastResumedPkg: String? = null
        var lastResumedTs = -1L
        var lastWaResumedTs = -1L
        var lastWaStoppedTs = -1L
        var lastScreenOffOrLockTs = -1L

        for (ev in sorted) {
            val pkg = ev.packageName
            when (ev.eventType) {
                EVENT_ACTIVITY_RESUMED -> {
                    if (!pkg.isNullOrBlank()) {
                        lastResumedPkg = pkg
                        lastResumedTs = ev.timeStampMs
                        if (pkg in WhatsAppNotificationParser.SUPPORTED_PACKAGES) {
                            lastWaResumedTs = ev.timeStampMs
                        }
                    }
                }
                EVENT_ACTIVITY_STOPPED -> {
                    if (pkg in WhatsAppNotificationParser.SUPPORTED_PACKAGES) {
                        lastWaStoppedTs = ev.timeStampMs
                    }
                }
                EVENT_SCREEN_NON_INTERACTIVE,
                EVENT_KEYGUARD_SHOWN,
                -> {
                    lastScreenOffOrLockTs = ev.timeStampMs
                }
            }
        }

        if (lastResumedPkg == null) return null
        if (lastScreenOffOrLockTs > lastResumedTs) return false
        if (lastResumedPkg !in WhatsAppNotificationParser.SUPPORTED_PACKAGES) return false
        if (lastWaStoppedTs > lastWaResumedTs) return false
        return true
    }

    private fun isScreenInteractiveAndUnlocked(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return false
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) return false
        return true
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
