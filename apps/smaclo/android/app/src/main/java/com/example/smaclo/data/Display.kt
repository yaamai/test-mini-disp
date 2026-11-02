package com.example.smaclo.data

import java.time.Instant
import java.util.UUID

/**
 * Represents the BLE display device that receives data from the smartphone.
 *
 * Entity representing the commercial BLE display that shows time, notifications,
 * and weather information.
 */
data class Display(
    val id: UUID,
    val lastReceivedTime: Instant? = null,
    val lastNotification: String? = null,
    val lastWeather: String? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
)

/**
 * BLE connection state machine for the display.
 *
 * State transitions:
 * - disconnected --(pair)--> connected
 * - connected --(disconnect/revoke)--> disconnected
 * - connected --(timeout)--> reconnecting
 * - reconnecting --(success)--> connected
 * - reconnecting --(failure)--> disconnected
 */
enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTED,
    RECONNECTING,
    ;

    /**
     * Check if the display is currently connected and ready for data transfer.
     */
    val isConnected: Boolean
        get() = this == CONNECTED

    /**
     * Get the next valid states from the current state.
     */
    val nextStates: List<ConnectionStatus>
        get() =
            when (this) {
                DISCONNECTED -> listOf(CONNECTED)
                CONNECTED -> listOf(DISCONNECTED, RECONNECTING)
                RECONNECTING -> listOf(CONNECTED, DISCONNECTED)
            }

    /**
     * Check if a transition to the given state is valid.
     */
    fun canTransitionTo(target: ConnectionStatus): Boolean {
        return target in nextStates
    }
}
