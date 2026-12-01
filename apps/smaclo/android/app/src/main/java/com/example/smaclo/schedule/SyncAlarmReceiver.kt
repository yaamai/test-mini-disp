package com.example.smaclo.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.smaclo.BleManagerTransportAdapter
import com.example.smaclo.LastSyncRecord
import com.example.smaclo.LastSyncTracker
import com.example.smaclo.TimeSyncManager
import com.example.smaclo.WeatherManager
import com.example.smaclo.connection.AutoConnectPolicy
import com.example.smaclo.connection.ConnectionManager
import com.example.smaclo.data.AppSettings
import com.example.smaclo.log.AppLogger
import com.example.smaclo.service.SyncForegroundService
import com.example.smaclo.weather.WeatherApiKey
import com.example.smaclo.weather.WeatherLocationProvider
import com.example.smaclo.weather.WeatherRepository
import com.example.smaclo.weather.createWeatherApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Receives alarm broadcasts from SyncScheduler and triggers the appropriate sync job.
 *
 * This receiver is registered in AndroidManifest.xml and handles:
 * - Time correction jobs
 * - Weather update jobs
 */
class SyncAlarmReceiver : BroadcastReceiver() {
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val jobType = intent.getStringExtra(SyncScheduler.EXTRA_JOB_TYPE)
        val requestCode = intent.getIntExtra(SyncScheduler.EXTRA_REQUEST_CODE, -1)

        AppLogger.i(TAG, "Alarm received: jobType=$jobType, requestCode=$requestCode")

        when (jobType) {
            SyncScheduler.JOB_TYPE_TIME_SYNC -> {
                handleTimeSync(context)
            }
            SyncScheduler.JOB_TYPE_WEATHER_UPDATE -> {
                handleWeatherUpdate(context)
            }
            else -> {
                AppLogger.w(TAG, "Unknown job type: $jobType")
            }
        }

        // Reschedule the next occurrence (for repeating jobs)
        rescheduleJob(context, jobType)
    }

    private fun handleTimeSync(context: Context) {
        AppLogger.d(TAG, "Executing time sync job")

        coroutineScope.launch {
            try {
                val appSettings = AppSettings(context)

                // 003 FR-011: manual disconnect suspends scheduled connects;
                // the job still reschedules itself (handled in onReceive).
                if (AutoConnectPolicy.decide(appSettings.autoConnectSuspended) == AutoConnectPolicy.Decision.SKIP) {
                    AppLogger.i(TAG, "Time sync skipped: manual disconnect in effect")
                    return@launch
                }

                val displayAddress = appSettings.pairedDisplayAddress
                if (displayAddress == null) {
                    AppLogger.w(TAG, "No display paired, skipping time sync")
                    return@launch
                }

                // 008 FR-037: reuse the single link (bounded wait) instead of
                // opening a transient GATT of our own.
                if (!ConnectionManager.ensureConnected()) {
                    AppLogger.i(TAG, "Time sync skipped: no connection available")
                    return@launch
                }

                val transport = BleManagerTransportAdapter(ConnectionManager.bleManager)
                val timeSyncManager = TimeSyncManager(transport)

                // Perform time sync
                val result = timeSyncManager.syncNow()

                result.onSuccess { syncResult ->
                    AppLogger.i(TAG, "Time sync successful at ${syncResult.timestamp}")
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.TIME,
                            success = true,
                            detail = syncResult.timestamp.toString(),
                            at = Instant.now(),
                        ),
                    )
                }

                result.onFailure { error ->
                    AppLogger.e(TAG, "Time sync failed", error)
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.TIME,
                            success = false,
                            detail = error.message ?: error.toString(),
                            at = Instant.now(),
                        ),
                    )
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "Time sync job failed", e)
                LastSyncTracker.record(
                    LastSyncRecord(
                        kind = LastSyncRecord.Kind.TIME,
                        success = false,
                        detail = e.message ?: e.toString(),
                        at = Instant.now(),
                    ),
                )
            }
            // No GATT cleanup here (008 FR-037): the link belongs to
            // ConnectionManager and survives past this job.
        }
    }

    private fun handleWeatherUpdate(context: Context) {
        AppLogger.d(TAG, "Executing weather update job")

        coroutineScope.launch {
            try {
                val appSettings = AppSettings(context)

                // 003 FR-011: manual disconnect suspends the weather job too
                // (no fetch, no transmit); the schedule itself keeps running.
                if (AutoConnectPolicy.decide(appSettings.autoConnectSuspended) == AutoConnectPolicy.Decision.SKIP) {
                    AppLogger.i(TAG, "Weather update skipped: manual disconnect in effect")
                    return@launch
                }

                val displayAddress = appSettings.pairedDisplayAddress
                if (displayAddress == null) {
                    AppLogger.w(TAG, "No display paired, skipping weather update")
                    return@launch
                }

                // T052: location permission verification
                val hasLocationPermission =
                    WeatherLocationProvider.hasLocationPermission(context)

                val repository =
                    WeatherRepository(
                        api = createWeatherApi(),
                        apiKeyProvider = {
                            WeatherApiKey.resolve(
                                stored = appSettings.openWeatherMapApiKey,
                                builtIn = context.getString(com.example.smaclo.R.string.openweathermap_api_key),
                            )
                        },
                    )

                val transport =
                    object : WeatherManager.BleTransport {
                        override suspend fun writeData(payload: ByteArray) {
                            ConnectionManager.bleManager.writeData(payload)
                        }
                    }

                val weatherManager =
                    WeatherManager(
                        dataSource = repository,
                        transport = transport,
                        intervalHoursProvider = { appSettings.weatherUpdateIntervalHours },
                        hasLocationPermission = { hasLocationPermission },
                        currentLocation = { WeatherLocationProvider.getCurrentLocation(context) },
                    )

                // 008 FR-037: reuse the single link instead of a transient GATT
                if (!ConnectionManager.ensureConnected()) {
                    AppLogger.i(TAG, "Weather update skipped: no connection available")
                    return@launch
                }

                val result = weatherManager.updateWeather()

                result.onSuccess { updateResult ->
                    val label =
                        updateResult.weather.conditions.name
                            .lowercase()
                            .replace('_', ' ')
                            .replaceFirstChar { it.uppercase() }
                    AppLogger.i(
                        TAG,
                        "Weather update ${if (updateResult.stale) "stale" else "fresh"}: " +
                            "${updateResult.weather.temperature}°C ${updateResult.weather.conditions}",
                    )
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.WEATHER,
                            success = true,
                            detail = "${updateResult.weather.temperature}°C $label",
                            at = Instant.now(),
                        ),
                    )
                }

                result.onFailure { error ->
                    AppLogger.e(TAG, "Weather update failed", error)
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.WEATHER,
                            success = false,
                            detail = error.message ?: error.toString(),
                            at = Instant.now(),
                        ),
                    )
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "Weather update job failed", e)
                LastSyncTracker.record(
                    LastSyncRecord(
                        kind = LastSyncRecord.Kind.WEATHER,
                        success = false,
                        detail = e.message ?: e.toString(),
                        at = Instant.now(),
                    ),
                )
            } finally {
                // 004 FR-023 honored without touching the link: the single
                // GATT stays with ConnectionManager (008 FR-037); we only
                // make sure the anchor service is back up.
                ensureForegroundService(context)
            }
        }
    }

    private fun rescheduleJob(
        context: Context,
        jobType: String?,
    ) {
        val scheduler = SyncScheduler(context)
        when (jobType) {
            SyncScheduler.JOB_TYPE_TIME_SYNC -> scheduler.scheduleTimeSync()
            SyncScheduler.JOB_TYPE_WEATHER_UPDATE -> scheduler.scheduleWeatherUpdate()
        }
    }

    private fun ensureForegroundService(context: Context) {
        // 003 FR-011: while a manual disconnect is in effect the service stays
        // down (its connect would be skipped anyway); Sync now / device select
        // restart it explicitly.
        if (AutoConnectPolicy.decide(AppSettings(context).autoConnectSuspended) ==
            AutoConnectPolicy.Decision.SKIP
        ) {
            AppLogger.i(TAG, "Foreground service not restarted: manual disconnect in effect")
            return
        }
        val serviceIntent = Intent(context, SyncForegroundService::class.java)
        try {
            context.startForegroundService(serviceIntent)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to start foreground service", e)
        }
    }

    companion object {
        private const val TAG = "SyncAlarmReceiver"
    }
}
