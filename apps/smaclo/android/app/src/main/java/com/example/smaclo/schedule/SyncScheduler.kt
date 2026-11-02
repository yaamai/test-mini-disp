package com.example.smaclo.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.smaclo.data.AppSettings
import com.example.smaclo.log.AppLogger

/**
 * Manages periodic sync jobs using AlarmManager.
 *
 * Schedules named periodic jobs:
 * - Time correction (default every 10 minutes)
 * - Weather update (default every 6 hours)
 *
 * Uses setExactAndAllowWhileIdle for reliable periodic execution.
 */
class SyncScheduler(private val context: Context) {
    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val appSettings = AppSettings(context)

    /**
     * Schedule the time correction job.
     */
    fun scheduleTimeSync() {
        val intervalMs = appSettings.timeSyncIntervalMinutes * 60 * 1000L
        scheduleJob(
            requestCode = REQUEST_CODE_TIME_SYNC,
            intervalMs = intervalMs,
            jobType = JOB_TYPE_TIME_SYNC,
        )
        AppLogger.i(TAG, "Time sync scheduled every ${appSettings.timeSyncIntervalMinutes} minutes")
    }

    /**
     * Schedule the weather update job.
     */
    fun scheduleWeatherUpdate() {
        val intervalMs = appSettings.weatherUpdateIntervalHours * 60 * 60 * 1000L
        scheduleJob(
            requestCode = REQUEST_CODE_WEATHER_UPDATE,
            intervalMs = intervalMs,
            jobType = JOB_TYPE_WEATHER_UPDATE,
        )
        AppLogger.i(TAG, "Weather update scheduled every ${appSettings.weatherUpdateIntervalHours} hours")
    }

    /**
     * Cancel the time correction job.
     */
    fun cancelTimeSync() {
        cancelJob(REQUEST_CODE_TIME_SYNC)
        AppLogger.d(TAG, "Time sync cancelled")
    }

    /**
     * Cancel the weather update job.
     */
    fun cancelWeatherUpdate() {
        cancelJob(REQUEST_CODE_WEATHER_UPDATE)
        AppLogger.d(TAG, "Weather update cancelled")
    }

    /**
     * Cancel all scheduled jobs.
     */
    fun cancelAll() {
        cancelTimeSync()
        cancelWeatherUpdate()
    }

    /**
     * Trigger an immediate one-time job (not repeating).
     */
    fun triggerImmediateJob(jobType: String) {
        val requestCode =
            when (jobType) {
                JOB_TYPE_TIME_SYNC -> REQUEST_CODE_TIME_SYNC
                JOB_TYPE_WEATHER_UPDATE -> REQUEST_CODE_WEATHER_UPDATE
                else -> throw IllegalArgumentException("Unknown job type: $jobType")
            }

        val intent = createIntent(requestCode, jobType)
        val pendingIntent = createPendingIntent(requestCode, intent)
        val triggerAt = System.currentTimeMillis() + IMMEDIATE_DELAY_MS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
        } else {
            alarmManager.setExact(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
        }

        AppLogger.d(TAG, "Immediate $jobType triggered")
    }

    private fun scheduleJob(
        requestCode: Int,
        intervalMs: Long,
        jobType: String,
    ) {
        val intent = createIntent(requestCode, jobType)
        val pendingIntent = createPendingIntent(requestCode, intent)
        val triggerAt = System.currentTimeMillis() + intervalMs

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            // Exact alarm permission revoked: fall back to an inexact alarm
            AppLogger.w(TAG, "Exact alarm permission not granted, using inexact alarm for $jobType")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
        } else {
            alarmManager.setRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                intervalMs,
                pendingIntent,
            )
        }
    }

    private fun cancelJob(requestCode: Int) {
        val intent = Intent(context, SyncAlarmReceiver::class.java)
        val pendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
        pendingIntent?.let { alarmManager.cancel(it) }
    }

    private fun createIntent(
        requestCode: Int,
        jobType: String,
    ): Intent {
        return Intent(context, SyncAlarmReceiver::class.java).apply {
            putExtra(EXTRA_JOB_TYPE, jobType)
            putExtra(EXTRA_REQUEST_CODE, requestCode)
        }
    }

    private fun createPendingIntent(
        requestCode: Int,
        intent: Intent,
    ): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val TAG = "SyncScheduler"

        const val JOB_TYPE_TIME_SYNC = "time_sync"
        const val JOB_TYPE_WEATHER_UPDATE = "weather_update"

        const val EXTRA_JOB_TYPE = "extra_job_type"
        const val EXTRA_REQUEST_CODE = "extra_request_code"

        private const val REQUEST_CODE_TIME_SYNC = 1001
        private const val REQUEST_CODE_WEATHER_UPDATE = 1002

        private const val IMMEDIATE_DELAY_MS = 1000L
    }
}
