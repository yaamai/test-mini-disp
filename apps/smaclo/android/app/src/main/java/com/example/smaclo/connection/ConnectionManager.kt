package com.example.smaclo.connection

import android.content.Context
import com.example.smaclo.BleManager
import com.example.smaclo.data.AppSettings
import com.example.smaclo.data.ConnectionStatus
import com.example.smaclo.log.AppLogger
import com.example.smaclo.service.NotificationTransferService
import com.example.smaclo.service.TransferBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Process-wide single connection owner (008 FR-037).
 *
 * Owns the only [BleManager]/GATT link and publishes the one status
 * everyone reads (Home UI, TransferBus, transfer gate). On every transition
 * to CONNECTED it publishes the transport, drains the notification retry
 * queue and starts the stable-window timer; on an unexpected DISCONNECTED
 * it dispatches [ReconnectPolicy] (008 FR-038: bounded burst → defer →
 * trigger), honoring `autoConnectSuspended` (003 FR-011).
 *
 * Initialized once from [com.example.smaclo.SmacloApplication.onCreate]
 * (same pattern as NotificationRuleStore.attach) before any activity,
 * service or receiver touches it.
 */
object ConnectionManager {
    private const val TAG = "ConnectionManager"

    /** Default wait for a connect when an alarm job needs the link. */
    private const val ENSURE_TIMEOUT_MS = 12_000L

    private lateinit var bleManagerInstance: BleManager
    private lateinit var appSettings: AppSettings
    private lateinit var policy: ReconnectPolicy
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var attemptJob: Job? = null
    private var stableJob: Job? = null

    @Volatile
    private var initialized = false

    /** The single status source (008 FR-037). */
    val status: StateFlow<ConnectionStatus>
        get() = bleManagerInstance.connectionStatus

    /** The single GATT owner — exposed for scanning and transport adapters. */
    val bleManager: BleManager
        get() = bleManagerInstance

    private val transportDelegate =
        object : NotificationTransferService.BleTransport {
            override suspend fun writeData(payload: ByteArray) {
                bleManagerInstance.writeData(payload)
            }

            override val isConnected: Boolean
                get() = initialized && bleManagerInstance.connectionStatus.value == ConnectionStatus.CONNECTED
        }

    /** Live transport for TransferBus / the listener / resend (published while connected). */
    val transport: NotificationTransferService.BleTransport
        get() = transportDelegate

    /** One-time wiring; safe to call repeatedly. */
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        bleManagerInstance = BleManager(app)
        appSettings = AppSettings(app)
        policy =
            ReconnectPolicy(
                attemptsProvider = { appSettings.reconnectAttempts },
                baseDelayMsProvider = { appSettings.reconnectBaseDelayMs },
                suspendedProvider = { appSettings.autoConnectSuspended },
            )
        initialized = true
        scope.launch {
            var previous = bleManagerInstance.connectionStatus.value
            bleManagerInstance.connectionStatus.collect { current ->
                if (current == previous) return@collect
                val old = previous
                previous = current
                onStatusChanged(old, current)
            }
        }
        AppLogger.i(TAG, "Initialized (single connection owner)")
    }

    /**
     * Automatic connect opportunity (service start, app start): a full
     * burst from cold start, one attempt while deferred, nothing while
     * suspended/connected/already bursting (008 FR-038 triggers).
     */
    fun requestAutoConnect() {
        checkInit()
        if (appSettings.autoConnectSuspended) {
            AppLogger.i(TAG, "Auto-connect skipped: manual disconnect in effect")
            return
        }
        if (bleManagerInstance.connectionStatus.value == ConnectionStatus.CONNECTED) {
            AppLogger.d(TAG, "Auto-connect skipped: already connected")
            return
        }
        AppLogger.d(TAG, "Auto-connect requested")
        handleNext(policy.onAutoTrigger())
    }

    /**
     * Ensure a link for a scheduled job (008 FR-037: alarm jobs reuse the
     * live link instead of opening their own GATT).
     *
     * @param timeoutMs how long to wait for a connect
     * @return true when a link is available for writing
     */
    suspend fun ensureConnected(timeoutMs: Long = ENSURE_TIMEOUT_MS): Boolean {
        checkInit()
        if (bleManagerInstance.connectionStatus.value == ConnectionStatus.CONNECTED) return true
        if (appSettings.autoConnectSuspended) {
            AppLogger.i(TAG, "ensureConnected: manual disconnect in effect")
            return false
        }
        handleNext(policy.onAutoTrigger())
        val connected =
            withTimeoutOrNull(timeoutMs) {
                bleManagerInstance.connectionStatus.first { it == ConnectionStatus.CONNECTED }
            } != null
        if (!connected) {
            AppLogger.w(TAG, "ensureConnected timed out after $timeoutMs ms")
        }
        return connected
    }

    /**
     * Explicit user connect (Sync now / device selection, 003 FR-011):
     * clears the suspension, resets the policy and connects immediately,
     * rethrowing the failure so the caller can report it. A failed manual
     * connect hands control back to the automatic burst schedule.
     */
    suspend fun connectNow() {
        checkInit()
        val address =
            appSettings.pairedDisplayAddress
                ?: error("No display paired")
        if (appSettings.autoConnectSuspended) {
            appSettings.autoConnectSuspended = false
            AppLogger.i(TAG, "Auto-connect re-enabled (manual connect)")
        }
        attemptJob?.cancel()
        policy.onManualConnect()
        try {
            bleManagerInstance.connect(address)
            AppLogger.i(TAG, "Manual connect succeeded ($address)")
        } catch (e: Exception) {
            handleNext(policy.onAttemptFailed())
            throw e
        }
    }

    /**
     * Manual disconnect (003 FR-011): suspend auto-connect, tear down the
     * single link and cancel every pending reconnect timer.
     */
    fun manualDisconnect() {
        checkInit()
        AppLogger.i(TAG, "Manual disconnect - suspending auto-connect")
        appSettings.autoConnectSuspended = true
        attemptJob?.cancel()
        stableJob?.cancel()
        policy.resetForManualDisconnect()
        bleManagerInstance.disconnect()
    }

    private fun onStatusChanged(
        old: ConnectionStatus,
        new: ConnectionStatus,
    ) {
        when (new) {
            ConnectionStatus.CONNECTED -> {
                AppLogger.logConnectionState(
                    deviceAddress = appSettings.pairedDisplayAddress ?: "unknown",
                    fromState = old.name,
                    toState = new.name,
                )
                TransferBus.publish(transportDelegate)
                handleNext(policy.onConnected())
                stableJob?.cancel()
                stableJob =
                    scope.launch {
                        delay(policy.stableWindowMs)
                        AppLogger.d(TAG, "Connection stable for ${policy.stableWindowMs} ms")
                        handleNext(policy.onStable())
                    }
                scope.launch { drainQueue() }
            }
            ConnectionStatus.DISCONNECTED -> {
                TransferBus.clear(transportDelegate)
                stableJob?.cancel()
                if (appSettings.autoConnectSuspended) {
                    policy.resetForManualDisconnect()
                    AppLogger.i(TAG, "Disconnected (manual disconnect in effect)")
                } else {
                    AppLogger.i(TAG, "Link lost (was $old) - evaluating auto-reconnect")
                    handleNext(policy.onUnexpectedDrop())
                }
            }
            ConnectionStatus.RECONNECTING -> {
                AppLogger.d(TAG, "Connect attempt in flight")
            }
        }
    }

    private fun handleNext(next: ReconnectPolicy.Next) {
        when (next) {
            is ReconnectPolicy.Next.ScheduleAttempt -> {
                attemptJob?.cancel()
                val delayMs = next.delayMs
                attemptJob =
                    scope.launch {
                        if (delayMs > 0) {
                            AppLogger.d(TAG, "Reconnect attempt scheduled in $delayMs ms")
                            delay(delayMs)
                        }
                        performAttempt()
                    }
            }
            ReconnectPolicy.Next.Defer ->
                AppLogger.i(TAG, "Auto-reconnect deferred (radio idle until next trigger)")
            ReconnectPolicy.Next.Ignore -> Unit
        }
    }

    private suspend fun performAttempt() {
        val address = appSettings.pairedDisplayAddress
        if (address == null) {
            AppLogger.w(TAG, "No display paired - reconnect attempt skipped")
            return
        }
        try {
            bleManagerInstance.connect(address)
            AppLogger.i(TAG, "Reconnect attempt succeeded ($address)")
        } catch (e: Exception) {
            AppLogger.w(TAG, "Reconnect attempt failed: ${e.message}")
            handleNext(policy.onAttemptFailed())
        }
    }

    private suspend fun drainQueue() {
        try {
            val sent = TransferBus.transfer.drainQueue(transportDelegate)
            if (sent > 0) {
                AppLogger.i(TAG, "Drained $sent queued notification(s)")
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Queue drain failed", e)
        }
    }

    private fun checkInit() {
        check(initialized) { "ConnectionManager.init() must run in SmacloApplication.onCreate first" }
    }
}
