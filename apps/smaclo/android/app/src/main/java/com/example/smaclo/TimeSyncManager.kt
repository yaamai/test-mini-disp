package com.example.smaclo

import com.example.smaclo.ble.TimeCommandEncoder
import com.example.smaclo.data.AppSettings
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Manages time synchronization with the BLE display.
 *
 * Responsibilities:
 * - Encode current device time to the fixed 10-byte protocol
 * - Write the payload through BLE transport
 * - Retry with backoff when the connection drops
 * - Return success/failure result
 *
 * The encoder resolves the instant to device-local wall-clock time before encoding
 * (the protocol carries no time zone/offset field).
 */
class TimeSyncManager(
    private val transport: BleTransport,
    private val encoder: TimeCommandEncoder = TimeCommandEncoder(),
) {
    /**
     * Perform an immediate time sync using the current device time.
     *
     * @param maxRetries Maximum number of retry attempts on failure
     * @param initialBackoffMs Initial backoff delay in milliseconds
     * @return TimeSyncResult indicating success or failure
     */
    suspend fun syncNow(
        maxRetries: Int = DEFAULT_MAX_RETRIES,
        initialBackoffMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
    ): Result<TimeSyncResult> {
        return syncAt(ZonedDateTime.now(), maxRetries, initialBackoffMs)
    }

    /**
     * Sync time at a specific ZonedDateTime.
     *
     * @param dateTime The time to sync (will be converted to device-local time)
     * @param maxRetries Maximum number of retry attempts on failure
     * @param initialBackoffMs Initial backoff delay in milliseconds
     * @return TimeSyncResult indicating success or failure
     */
    suspend fun syncAt(
        dateTime: ZonedDateTime,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
        initialBackoffMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
    ): Result<TimeSyncResult> {
        var lastException: Exception? = null
        var backoffMs = initialBackoffMs

        repeat(maxRetries + 1) { attempt ->
            try {
                AppLogger.d(TAG, "Time sync attempt ${attempt + 1}/${maxRetries + 1}")

                // Encode the time payload
                val payload = encoder.encodeSetTime(dateTime)

                // Write through BLE transport
                transport.writeData(payload)

                AppLogger.logBleOperation(
                    operation = "TIME_SYNC",
                    payload = payload,
                    success = true,
                )

                val result =
                    TimeSyncResult(
                        success = true,
                        timestamp = Instant.now(),
                    )
                return Result.success(result)
            } catch (e: Exception) {
                lastException = e
                AppLogger.logBleOperation(
                    operation = "TIME_SYNC",
                    payload = byteArrayOf(),
                    success = false,
                    errorMessage = e.message,
                )

                if (attempt < maxRetries) {
                    AppLogger.d(TAG, "Retrying after ${backoffMs}ms backoff")
                    delay(backoffMs)
                    backoffMs = (backoffMs * BACKOFF_MULTIPLIER).toLong()
                }
            }
        }

        // All retries exhausted
        AppLogger.e(TAG, "Time sync failed after ${maxRetries + 1} attempts", lastException)
        return Result.failure(
            lastException ?: IllegalStateException("Time sync failed"),
        )
    }

    /**
     * Get the default sync interval in milliseconds.
     */
    fun getDefaultSyncIntervalMs(appSettings: AppSettings): Long {
        return appSettings.timeSyncIntervalMinutes * 60 * 1000L
    }

    /**
     * Transport interface for BLE operations.
     * Allows injecting either real BleManager or FakeBleTransport for testing.
     */
    interface BleTransport {
        suspend fun writeData(payload: ByteArray)
    }

    companion object {
        private const val TAG = "TimeSyncManager"
        private const val DEFAULT_MAX_RETRIES = 2
        private const val DEFAULT_INITIAL_BACKOFF_MS = 1000L
        private const val BACKOFF_MULTIPLIER = 2.0
    }
}

/**
 * Result of a time synchronization attempt.
 *
 * @property success Whether the sync succeeded
 * @property timestamp When the sync completed
 */
data class TimeSyncResult(
    val success: Boolean,
    val timestamp: Instant,
)
