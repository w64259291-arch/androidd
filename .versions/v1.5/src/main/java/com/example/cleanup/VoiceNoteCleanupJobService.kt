package com.example.cleanup

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.OidoBtApplication
import com.example.data.EventOutcome
import com.example.data.MessageKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VoiceNoteCleanupJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? OidoBtApplication ?: return false
        val container = app.container

        jobScope.launch {
            try {
                val settings = container.preferencesRepository.getCurrentSettings()
                if (settings.autoCleanupEnabled) {
                    val result = container.storageManager.cleanupOldVoiceNotes(
                        retentionHours = settings.cleanupRetentionHours,
                        safTreeUri = settings.safTreeUri,
                    )
                    container.preferencesRepository.recordCleanup(result)
                    if (result.deletedCount > 0) {
                        container.activityLogStore.addEvent(
                            sender = "Limpieza automática",
                            preview = "${result.deletedCount} notas .opus eliminadas",
                            kind = MessageKind.TEST,
                            outcome = EventOutcome.READ_TTS,
                            detail = "Espacio liberado: ${formatBytesShort(result.freedBytes)}",
                        )
                    }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        jobScope.cancel()
        return true
    }

    private fun formatBytesShort(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 0.1) String.format("%.1f MB", mb) else "${bytes / 1024} KB"
    }
}
