package com.example.smaclo.service

/**
 * Process-wide holder of the live BLE transport (research R1, contract C3/C5).
 *
 * The transport is published by its owners after a successful connect
 * ([SyncForegroundService], `MainActivity`) and cleared by the same instance on teardown
 * (self-matching clear). Readers ([SmacloNotificationListenerService], the workbench
 * resend action) observe only a nullable transport - there is no lifecycle ownership and
 * publish happens on connect only.
 *
 * It also holds the single [NotificationTransferService] used by every queue producer and
 * consumer (listener fallback queue, foreground-service drain), so a notification queued
 * while disconnected is replayed when the display reconnects.
 */
object TransferBus {
    private val lock = Any()

    private var current: NotificationTransferService.BleTransport? = null

    /** Shared notification transfer service (single retry queue across the process). */
    val transfer: NotificationTransferService = NotificationTransferService()

    /** The currently published transport, or null when none is available. */
    val transport: NotificationTransferService.BleTransport?
        get() = synchronized(lock) { current }

    /**
     * Publish the transport of a connection owner. Called after a successful connect.
     */
    fun publish(transport: NotificationTransferService.BleTransport) {
        synchronized(lock) {
            current = transport
        }
    }

    /**
     * Clear the published transport, but only when it is still the calling owner's
     * instance (self-matching clear - a newer owner's transport survives).
     */
    fun clear(transport: NotificationTransferService.BleTransport) {
        synchronized(lock) {
            if (current === transport) {
                current = null
            }
        }
    }
}
