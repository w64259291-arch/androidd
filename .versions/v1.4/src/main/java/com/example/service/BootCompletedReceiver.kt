package com.example.service

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import com.example.OidoBtApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isAutoShutdown = action == AutoShutdownScheduler.ACTION_AUTO_SHUTDOWN
        val isRescheduleOrRestart = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == OidoBtKeepAliveService.ACTION_RESTART_KEEP_ALIVE
        if (!isAutoShutdown && !isRescheduleOrRestart) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? OidoBtApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (isAutoShutdown) {
                    AutoShutdownScheduler.performShutdownIfDue(
                        context = context,
                        forceFromAlarm = true,
                    )
                    return@launch
                }

                val settings = app?.container?.preferencesRepository?.getCurrentSettings()
                if (settings?.serviceEnabled == true) {
                    AutoShutdownScheduler.schedule(context)
                    OidoBtKeepAliveService.sync(context, serviceEnabled = true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                        WhatsAppAudioListenerService.isNotificationAccessEnabled(context)
                    ) {
                        runCatching {
                            NotificationListenerService.requestRebind(
                                ComponentName(context, WhatsAppAudioListenerService::class.java),
                            )
                        }
                    }
                } else {
                    AutoShutdownScheduler.cancel(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
