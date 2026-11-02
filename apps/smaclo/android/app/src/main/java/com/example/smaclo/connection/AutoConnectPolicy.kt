package com.example.smaclo.connection

import com.example.smaclo.data.ConnectionStatus

/**
 * Pure decisions for manual disconnect / auto-connect suspension (003 FR-011).
 *
 * While `autoConnectSuspended` is set (persisted in AppSettings after a manual
 * disconnect), every automatic connect path - foreground service start, periodic
 * time-sync and weather jobs - must skip connecting until the user explicitly
 * reconnects via Sync now or device selection.
 */
object AutoConnectPolicy {
    /** What an automatic/scheduled connect path should do. */
    enum class Decision {
        /** Proceed with the connect attempt. */
        CONNECT,

        /** Skip connecting (manual disconnect in effect); caller logs the skip. */
        SKIP,
    }

    /**
     * Decide whether automatic/scheduled connect paths may connect.
     *
     * @param suspended Value of the persisted auto-connect suspension flag
     * @return [Decision.CONNECT] when not suspended, [Decision.SKIP] while suspended
     */
    fun decide(suspended: Boolean): Decision = if (suspended) Decision.SKIP else Decision.CONNECT

    /**
     * Whether the disconnect action should be offered for the given status.
     *
     * @param status Current connection status
     * @return true while CONNECTED or RECONNECTING (something to release)
     */
    fun disconnectActionAvailable(status: ConnectionStatus): Boolean =
        status == ConnectionStatus.CONNECTED || status == ConnectionStatus.RECONNECTING
}
