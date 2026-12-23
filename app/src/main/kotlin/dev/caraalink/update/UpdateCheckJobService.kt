package dev.caraalink.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.UpdateFrequency

/**
 * Periodic background job that checks GitHub Releases for newer EasyautoLink versions
 * even when the app is closed, posting an update notification if one is available.
 * Survives device reboots via [JobInfo.Builder.setPersisted].
 */
class UpdateCheckJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        if (!AppSettings.updateNotifyEnabled(applicationContext) ||
            AppSettings.updateFrequency(applicationContext) == UpdateFrequency.OFF
        ) {
            return false
        }
        Log.i(TAG, "Running scheduled background update check")
        UpdateManager.checkNow(applicationContext, manual = false) {
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Retry on next maintenance window if interrupted by the system.
        return true
    }

    companion object {
        private const val TAG = "UpdateCheckJobService"
        private const val JOB_ID = 9042
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val WEEK_MS = 7L * DAY_MS
        private const val DAILY_FLEX_MS = 2L * 60L * 60L * 1000L
        private const val WEEKLY_FLEX_MS = 12L * 60L * 60L * 1000L

        /** Schedules, updates, or cancels the periodic background update check to match settings. */
        fun syncSchedule(context: Context) {
            val appContext = context.applicationContext
            val scheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
            val freq = AppSettings.updateFrequency(appContext)
            val notifyEnabled = AppSettings.updateNotifyEnabled(appContext)

            if (!notifyEnabled || freq == UpdateFrequency.OFF) {
                scheduler.cancel(JOB_ID)
                return
            }

            val intervalMs = when (freq) {
                UpdateFrequency.DAILY -> DAY_MS
                UpdateFrequency.WEEKLY -> WEEK_MS
                UpdateFrequency.OFF -> return
            }
            val flexMs = when (freq) {
                UpdateFrequency.DAILY -> DAILY_FLEX_MS
                UpdateFrequency.WEEKLY -> WEEKLY_FLEX_MS
                UpdateFrequency.OFF -> return
            }

            val existing = scheduler.getPendingJob(JOB_ID)
            if (existing != null &&
                existing.intervalMillis == intervalMs &&
                existing.flexMillis == flexMs &&
                existing.networkType == JobInfo.NETWORK_TYPE_ANY &&
                existing.isPersisted
            ) {
                return
            }

            val job = JobInfo.Builder(
                JOB_ID,
                ComponentName(appContext, UpdateCheckJobService::class.java),
            )
                .setPeriodic(intervalMs, flexMs)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()

            val result = runCatching { scheduler.schedule(job) }.getOrDefault(JobScheduler.RESULT_FAILURE)
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Failed to schedule background update job (freq=$freq)")
            }
        }
    }
}
