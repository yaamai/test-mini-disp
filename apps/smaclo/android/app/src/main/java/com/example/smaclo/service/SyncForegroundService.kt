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
import com.example.smaclo.BleManager
import com.example.smaclo.BleManagerTransportAdapter
import com.example.smaclo.MainActivity
import com.example.smaclo.R
import com.example.smaclo.TimeSyncManager
import com.example.smaclo.connection.AutoConnectPolicy
import com.example.smaclo.data.AppSettings
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the BLE connection alive for periodic sync operations.
 *
 * Required by Android for long-running BLE operations. Uses
 * foregroundServiceType="connectedDevice" as declared in AndroidManifest.xml.
 *
 * Responsibilities:
 * - Maintain BLE connection (skipped while manual disconnect is in effect, 003 FR-011)
 * - Coordinate time sync and weather updates
 * - Handle notification transfer queue
 * - Release its GATT connection on demand via [releaseConnection] (manual disconnect)
 */
class SyncForegroundService : Service() {
    private var notificationManager: NotificationManager? = null
    private lateinit var bleManager: BleManager
    private lateinit var appSettings: AppSettings
    private lateinit var timeSyncManager: TimeSyncManager

    /** Transport wrapper published to [TransferBus] after a successful connect (T003). */
    private val bleTransport =
        object : NotificationTransferService.BleTransport {
            override suspend fun writeData(payload: ByteArray) {
                bleManager.writeData(payload)
            }

            override val isConnected: Boolean
                get() =
                    bleManager.connectionStatus.value ==
                        com.example.smaclo.data.ConnectionStatus.CONNECTED
        }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        AppLogger.i(TAG, "SyncForegroundService created")

        bleManager = BleManager(this)
        appSettings = AppSettings(this)
        timeSyncManager = TimeSyncManager(BleManagerTransportAdapter(bleManager))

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

        // Connect to paired display if available
        connectToDisplay()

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
        TransferBus.clear(bleTransport)
        serviceScope.cancel()
        bleManager.cleanup()
    }

    /**
     * Release this service's GATT connection on behalf of a manual disconnect
     * (003 FR-011): clears its published transport and disconnects, so the
     * display link is actually free for other apps.
     */
    fun releaseConnection() {
        AppLogger.i(TAG, "Releasing service BLE connection (manual disconnect)")
        TransferBus.clear(bleTransport)
        bleManager.disconnect()
    }

    /**
     * Get the notification transfer service for external use.
     */
    fun getNotificationTransferService(): NotificationTransferService {
        return TransferBus.transfer
    }

    private fun connectToDisplay() {
        val displayAddress = appSettings.pairedDisplayAddress
        if (displayAddress == null) {
            AppLogger.w(TAG, "No display paired")
            return
        }

        // 003 FR-011: never auto-reconnect while a manual disconnect is in effect
        if (AutoConnectPolicy.decide(appSettings.autoConnectSuspended) == AutoConnectPolicy.Decision.SKIP) {
            AppLogger.i(TAG, "Auto-connect skipped: manual disconnect in effect")
            return
        }

        serviceScope.launch {
            try {
                bleManager.connect(displayAddress)
                AppLogger.i(TAG, "Connected to display $displayAddress")

                // Publish the live transport for the listener / workbench resend,
                // then drain the shared retry queue after reconnect.
                TransferBus.publish(bleTransport)
                TransferBus.transfer.drainQueue(bleTransport)
            } catch (e: Exception) {
                AppLogger.e(TAG, "Failed to connect to display", e)
            }
        }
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
