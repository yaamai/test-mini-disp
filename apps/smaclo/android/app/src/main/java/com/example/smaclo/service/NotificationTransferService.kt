package com.example.smaclo.service

import com.example.smaclo.ble.NotificationCommandEncoder
import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.data.NotificationSummary.Priority
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Service that handles transferring notifications to the BLE display.
 *
 * Responsibilities:
 * - Encode NotificationSummary to BLE payload
 * - Write through BLE transport
 * - Queue failures for retry
 * - Drain queue when display reconnects
 * - Order high priority notifications before medium/low
 */
class NotificationTransferService(
    private val encoder: NotificationCommandEncoder = NotificationCommandEncoder(),
) {
    /** Queue of notifications waiting to be sent (or retried). */
    private val retryQueue = ConcurrentLinkedDeque<NotificationSummary>()

    private val _queueSize = MutableStateFlow(0)
    val queueSize: StateFlow<Int> = _queueSize.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** Transport interface for BLE writes. */
    interface BleTransport {
        suspend fun writeData(payload: ByteArray)

        val isConnected: Boolean
    }

    /**
     * Process a notification for transfer.
     *
     * @param summary The notification to transfer
     * @param transport BLE transport for writing
     * @return true if the notification was sent successfully
     */
    suspend fun transferNotification(
        summary: NotificationSummary,
        transport: BleTransport,
    ): Boolean {
        if (!transport.isConnected) {
            AppLogger.d(TAG, "Not connected, queuing notification")
            queueNotification(summary)
            return false
        }

        return try {
            val payload = encoder.encode(summary)
            transport.writeData(payload)

            AppLogger.logBleOperation(
                operation = "NOTIFICATION",
                payload = payload,
                success = true,
            )

            _lastError.value = null
            true
        } catch (e: Exception) {
            AppLogger.logBleOperation(
                operation = "NOTIFICATION",
                payload = byteArrayOf(),
                success = false,
                errorMessage = e.message,
            )
            _lastError.value = e.message

            // Queue for retry
            queueNotification(summary)
            false
        }
    }

    /**
     * Transfer a notification WITHOUT the queue-on-failure side effect.
     *
     * Used by the workbench resend path (contracts C3): same encoder and logging as
     * [transferNotification], but a disconnected transport or a write failure is
     * reported to the caller and never queued - the live path's queue behavior is
     * unchanged.
     *
     * @param summary The notification to transfer
     * @param transport BLE transport for writing
     * @return true if the payload was written successfully
     */
    suspend fun transferNow(
        summary: NotificationSummary,
        transport: BleTransport,
    ): Boolean {
        if (!transport.isConnected) {
            AppLogger.w(TAG, "Resend aborted: transport not connected (nothing queued)")
            _lastError.value = "display not connected"
            return false
        }

        return try {
            val payload = encoder.encode(summary)
            transport.writeData(payload)

            AppLogger.logBleOperation(
                operation = "NOTIFICATION_RESEND",
                payload = payload,
                success = true,
            )

            _lastError.value = null
            true
        } catch (e: Exception) {
            AppLogger.logBleOperation(
                operation = "NOTIFICATION_RESEND",
                payload = byteArrayOf(),
                success = false,
                errorMessage = e.message,
            )
            _lastError.value = e.message
            false
        }
    }

    /**
     * Queue a notification for later delivery.
     *
     * Notifications are queued in priority order (HIGH first, then MEDIUM, then LOW).
     *
     * @param summary The notification to queue
     */
    fun queueNotification(summary: NotificationSummary) {
        // Insert in priority order
        if (summary.priority == Priority.HIGH) {
            // High priority goes to front
            retryQueue.addFirst(summary)
        } else {
            // Medium/Low go to back
            retryQueue.add(summary)
        }

        _queueSize.value = retryQueue.size
        AppLogger.d(
            TAG,
            "Notification queued: priority=${summary.priority}, " +
                "queueSize=${retryQueue.size}",
        )
    }

    /**
     * Drain the retry queue when the display reconnects.
     *
     * Sends queued notifications in priority order.
     *
     * @param transport BLE transport for writing
     * @return Number of notifications successfully sent
     */
    suspend fun drainQueue(transport: BleTransport): Int {
        if (!transport.isConnected) {
            AppLogger.w(TAG, "Cannot drain queue: not connected")
            return 0
        }

        var sentCount = 0
        val failedNotifications = mutableListOf<NotificationSummary>()

        // Sort queue by priority (HIGH first)
        val sortedQueue = retryQueue.sortedByDescending { it.priority.ordinal }

        for (summary in sortedQueue) {
            try {
                val payload = encoder.encode(summary)
                transport.writeData(payload)

                AppLogger.logBleOperation(
                    operation = "NOTIFICATION_RETRY",
                    payload = payload,
                    success = true,
                )

                sentCount++
                retryQueue.remove(summary)
            } catch (e: Exception) {
                AppLogger.logBleOperation(
                    operation = "NOTIFICATION_RETRY",
                    payload = byteArrayOf(),
                    success = false,
                    errorMessage = e.message,
                )
                failedNotifications.add(summary)
            }
        }

        // Remove successfully sent notifications from queue
        // (failed ones stay in queue for next attempt)
        _queueSize.value = retryQueue.size

        AppLogger.i(
            TAG,
            "Queue drained: sent=$sentCount, remaining=${retryQueue.size}",
        )

        return sentCount
    }

    /**
     * Get the current queue size.
     */
    fun getQueueSize(): Int {
        return retryQueue.size
    }

    /**
     * Clear the retry queue.
     */
    fun clearQueue() {
        retryQueue.clear()
        _queueSize.value = 0
        AppLogger.d(TAG, "Retry queue cleared")
    }

    /**
     * Check if a notification with the same ID is already queued.
     */
    fun isQueued(notificationId: java.util.UUID): Boolean {
        return retryQueue.any { it.id == notificationId }
    }

    companion object {
        private const val TAG = "NotificationTransferService"
    }
}
