package com.example.smaclo.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.smaclo.ble.NotificationIconMapper
import com.example.smaclo.data.AppSettings
import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.NotificationHistoryEntry
import com.example.smaclo.notification.NotificationHistoryStore
import com.example.smaclo.notification.NotificationIconResolver
import com.example.smaclo.notification.NotificationRuleFormatter
import com.example.smaclo.notification.NotificationRuleStore
import com.example.smaclo.notification.NotificationTransferGate
import com.example.smaclo.notification.PackageFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Notification Listener Service that captures notifications and forwards them to the display.
 *
 * Requires the user to grant notification access in Android settings.
 * Registered in AndroidManifest.xml with BIND_NOTIFICATION_LISTENER_SERVICE permission.
 *
 * Responsibilities:
 * - Capture posted notifications
 * - Convert to NotificationSummary with title/body truncation
 * - Map icon from package name
 * - Forward to NotificationTransferService for BLE transmission
 */
class SmacloNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        AppLogger.i(TAG, "Notification listener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        AppLogger.w(TAG, "Notification listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)

        if (sbn == null) return

        // Skip ongoing notifications (media playback, etc.)
        if (sbn.isOngoing) {
            AppLogger.d(TAG, "Skipping ongoing notification: ${sbn.packageName}")
            return
        }

        // Skip our own notifications. Skip packages blocked by the (temporary)
        // package filter (007 FR-036): blocked packages are excluded BEFORE
        // capture - they never enter the history and never transfer.
        val isSelf = sbn.packageName == packageName
        val appSettings = AppSettings(this)
        if (
            isSelf ||
            !PackageFilter.shouldCapture(
                sourcePackage = sbn.packageName,
                blocked = appSettings.blockedPackages,
                enabled = appSettings.blockedPackagesFilterEnabled,
            )
        ) {
            if (!isSelf) {
                AppLogger.d(TAG, "Skipping filtered package: ${sbn.packageName}")
            }
            return
        }

        try {
            val summary = extractNotificationSummary(sbn)
            if (summary != null) {
                // Record history for exactly the notifications entering the transfer
                // pipeline (contract C2), before the transport branch (T008).
                val entry =
                    NotificationHistoryEntry.create(
                        title = summary.title,
                        body = summary.body,
                        sourcePackage = summary.sourcePackage ?: "unknown",
                        capturedAt = summary.timestamp,
                    )
                NotificationHistoryStore.capture(entry)

                AppLogger.d(
                    TAG,
                    "Notification captured: ${summary.sourcePackage} " +
                        "title='${summary.title}' priority=${summary.priority}",
                )

                // 003 FR-015: strict rule gate - nothing leaves the phone unless at
                // least one rule is satisfied. Capture above stays ungated (C2).
                val rules = NotificationRuleStore.rules.value
                if (!NotificationTransferGate.shouldTransfer(entry, rules)) {
                    AppLogger.i(
                        TAG,
                        "Notification held by rule gate (no satisfied rule): " +
                            "${summary.sourcePackage} '${summary.title}'",
                    )
                    return
                }

                // FR-010: apply the send-icon override of the first satisfied rule
                // (auto = package-mapped icon when no rule declares one).
                val icon =
                    NotificationIconResolver.resolveIcon(
                        rules = rules,
                        entry = entry,
                        fallbackIcon = NotificationIconMapper.mapPackageToIcon(summary.sourcePackage),
                    )
                // 003 FR-017: message format of the first satisfied rule with one
                // (null -> encoder falls back to default `title: body`).
                val customMessage = NotificationRuleFormatter.resolveMessage(entry, rules)
                val transferable = summary.copy(icon = icon, customMessage = customMessage)

                // Transfer to display if a transport is published (research R1)
                val transport = TransferBus.transport
                if (transport != null) {
                    AppLogger.d(TAG, "Notification path: transfer via TransferBus transport")
                    serviceScope.launch {
                        TransferBus.transfer.transferNotification(transferable, transport)
                    }
                } else {
                    // Queue in the shared service for later delivery on reconnect
                    TransferBus.transfer.queueNotification(transferable)
                    AppLogger.d(
                        TAG,
                        "Notification path: queued (no transport published): ${summary.title}",
                    )
                }
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to process notification", e)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        AppLogger.d(TAG, "Notification removed: ${sbn?.packageName}")
    }

    /**
     * Get the notification transfer service for queue management.
     */
    fun getTransferService(): NotificationTransferService {
        return TransferBus.transfer
    }

    /**
     * Extract a NotificationSummary from a StatusBarNotification.
     *
     * @param sbn The StatusBarNotification to process
     * @return NotificationSummary, or null if the notification should be skipped
     */
    private fun extractNotificationSummary(sbn: StatusBarNotification): NotificationSummary? {
        val notification = sbn.notification
        val extras = notification.extras

        // Extract title and text
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        // Use big text if available (expanded notifications), otherwise regular text
        val body = bigText ?: text

        // Skip if both title and body are empty
        if (title.isEmpty() && body.isEmpty()) {
            AppLogger.d(TAG, "Skipping empty notification from ${sbn.packageName}")
            return null
        }

        // Determine priority from notification importance
        val priority =
            when (notification.priority) {
                Notification.PRIORITY_HIGH, Notification.PRIORITY_MAX ->
                    NotificationSummary.Priority.HIGH
                Notification.PRIORITY_LOW, Notification.PRIORITY_MIN ->
                    NotificationSummary.Priority.LOW
                else ->
                    NotificationSummary.Priority.MEDIUM
            }

        // Create summary with automatic truncation
        return NotificationSummary.create(
            title = title,
            body = body,
            timestamp = Instant.ofEpochMilli(sbn.postTime),
            priority = priority,
            sourcePackage = sbn.packageName,
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "NotificationListener"
    }
}
