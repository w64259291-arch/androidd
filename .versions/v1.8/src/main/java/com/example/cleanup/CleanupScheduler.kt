package com.example.cleanup

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.TimeUnit

class CleanupScheduler(private val context: Context) {

    private val jobScheduler =
        context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

    fun syncSchedule(autoCleanupEnabled: Boolean) {
        if (autoCleanupEnabled) {
            scheduleDailyCleanup()
        } else {
            cancelDailyCleanup()
        }
    }

    fun scheduleDailyCleanup() {
        val existing = jobScheduler.getPendingJob(CLEANUP_JOB_ID)
        if (existing != null) return

        val component = ComponentName(context, VoiceNoteCleanupJobService::class.java)
        val jobInfo = JobInfo.Builder(CLEANUP_JOB_ID, component)
            .setPeriodic(TimeUnit.HOURS.toMillis(24))
            .setPersisted(true)
            .setRequiresBatteryNotLow(false)
            .build()

        jobScheduler.schedule(jobInfo)
    }

    fun cancelDailyCleanup() {
        jobScheduler.cancel(CLEANUP_JOB_ID)
    }

    companion object {
        const val CLEANUP_JOB_ID = 7401
    }
}
