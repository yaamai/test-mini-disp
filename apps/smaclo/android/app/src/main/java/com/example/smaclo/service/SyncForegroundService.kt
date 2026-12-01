package com.example.smaclo.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.smaclo.MainActivity
import com.example.smaclo.R
import com.example.smaclo.connection.ConnectionManager
import com.example.smaclo.data.AppSettings
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Foreground service that keeps the BLE connection alive for periodic sync operations.
 *
 * Required by Android for long-running BLE operations. Uses
 * foregroundServiceType="connectedDevice" as declared in AndroidManifest.xml.
 *
 * Responsibilities:
 * - Ask the single connection owner ([ConnectionManager]) to (re)connect on
 *   start, skipped while a manual disconnect is in effect (003 FR-011)
 * - Serve as the Android-visible anchor for the sync notification
 *
 * It owns no GATT link of its own (008 FR-037): disconnecting the display
 * is [ConnectionManager.manualDisconnect]'s job, not onDestroy's.
 */
class SyncForegroundService : Service() {
    private var notificationManager: NotificationManager? = null
    private lateinit var appSettings: AppSettings

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        AppLogger.i(TAG, "SyncForegroundService created")

        appSettings = AppSettings(this)

        instance = this

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        AppLogger.d(TAG, "SyncForegroundService started")

        // Single-owner auto connect: full burst from cold start, one attempt
        // while deferred, nothing while suspended/connected (008 FR-037/038)
        ConnectionManager.requestAutoConnect()

        // Service runs until explicitly stopped
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.i(TAG, "SyncForegroundService destroyed")
        instance = null
        serviceScope.cancel()
        // The single link stays with ConnectionManager (008 FR-037)
    }

    /**
     * Get the notification transfer service for external use.
     */
    fun getNotificationTransferService(): NotificationTransferService {
        return TransferBus.transfer
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_sync_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notification_channel_sync_description)
                    setShowBadge(false)
                }

            notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val pendingIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_sync_title))
            .setContentText(getString(R.string.notification_sync_text))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val TAG = "SyncForegroundService"
        private const val CHANNEL_ID = "smaclo_sync_channel"
        private const val NOTIFICATION_ID = 1001

        /** Live instance (null while the service is not running); cleared in onDestroy. */
        @Volatile
        private var instance: SyncForegroundService? = null

        /** The running service instance, or null. */
        val current: SyncForegroundService?
            get() = instance
    }
}
