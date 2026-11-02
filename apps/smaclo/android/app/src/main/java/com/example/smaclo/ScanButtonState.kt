package com.example.smaclo

import com.example.smaclo.data.ConnectionStatus

/**
 * Enablement rule for the "Select Display" scan button.
 *
 * The button is enabled only when the app is fully DISCONNECTED and no scan
 * is in progress. In particular it must stay disabled while a display is
 * CONNECTED (field bug: scan-finish used to re-enable it unconditionally)
 * and while RECONNECTING (scanning would race the auto-reconnect logic).
 */
object ScanButtonState {
    /**
     * @param status current BLE connection status
     * @param scanning true while a device scan is running
     * @return true when the select/scan button may be pressed
     */
    fun isEnabled(
        status: ConnectionStatus,
        scanning: Boolean,
    ): Boolean = !scanning && status == ConnectionStatus.DISCONNECTED
}
