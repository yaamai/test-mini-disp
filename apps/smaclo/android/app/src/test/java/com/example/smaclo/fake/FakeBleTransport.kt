package com.example.smaclo.fake

import com.example.smaclo.ble.BleConstants
import com.example.smaclo.ble.BlePayloadValidator
import com.example.smaclo.data.ConnectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Test double for BLE transport.
 *
 * Records written payloads and simulates connect/disconnect so that
 * US1-US3 can be tested without hardware.
 *
 * Usage in tests:
 * ```kotlin
 * val fakeTransport = FakeBleTransport()
 * fakeTransport.simulateConnect()
 * fakeTransport.writeData(payload)
 * assertEquals(1, fakeTransport.writtenPayloads.size)
 * ```
 */
class FakeBleTransport {
    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _connectedDeviceAddress = MutableStateFlow<String?>(null)
    val connectedDeviceAddress: StateFlow<String?> = _connectedDeviceAddress.asStateFlow()

    /** All payloads written through this transport. */
    val writtenPayloads = mutableListOf<ByteArray>()

    /** All payloads that failed validation. */
    val rejectedPayloads = mutableListOf<ByteArray>()

    /** Whether writes should fail (simulates write errors). */
    var shouldFailWrites = false

    /** Whether connection should drop after N writes. */
    var disconnectAfterWrites: Int? = null

    /** Number of connection attempts. */
    var connectAttempts = 0

    /** Number of disconnection events. */
    var disconnectCount = 0

    /**
     * Simulate a successful BLE connection.
     */
    fun simulateConnect(address: String = "AA:BB:CC:DD:EE:FF") {
        connectAttempts++
        _connectionStatus.value = ConnectionStatus.CONNECTED
        _connectedDeviceAddress.value = address
    }

    /**
     * Simulate a BLE disconnection.
     */
    fun simulateDisconnect() {
        disconnectCount++
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _connectedDeviceAddress.value = null
    }

    /**
     * Simulate a connection timeout (transitions to RECONNECTING).
     */
    fun simulateConnectionTimeout() {
        _connectionStatus.value = ConnectionStatus.RECONNECTING
    }

    /**
     * Simulate a reconnection.
     */
    fun simulateReconnect(address: String = "AA:BB:CC:DD:EE:FF") {
        _connectionStatus.value = ConnectionStatus.CONNECTED
        _connectedDeviceAddress.value = address
    }

    /**
     * Write data through the fake transport.
     *
     * @param payload The raw payload bytes to write
     * @throws IllegalStateException if not connected or shouldFailWrites is true
     */
    fun writeData(payload: ByteArray) {
        if (_connectionStatus.value != ConnectionStatus.CONNECTED) {
            error("Not connected to a display")
        }

        // Validate payload
        try {
            BlePayloadValidator.validatePayload(payload)
        } catch (e: Exception) {
            rejectedPayloads.add(payload)
            throw e
        }

        if (shouldFailWrites) {
            error("Simulated write failure")
        }

        writtenPayloads.add(payload.copyOf())

        // Check if we should disconnect after this write
        disconnectAfterWrites?.let { threshold ->
            if (writtenPayloads.size >= threshold) {
                simulateDisconnect()
            }
        }
    }

    /**
     * Get the last written payload.
     */
    fun lastWrittenPayload(): ByteArray? {
        return writtenPayloads.lastOrNull()
    }

    /**
     * Get all written payloads of a specific type (based on head byte).
     */
    fun getPayloadsByType(headByte: Int): List<ByteArray> {
        return writtenPayloads.filter {
            it.isNotEmpty() && (it[0].toInt() and 0xFF) == headByte
        }
    }

    /**
     * Get all time sync payloads.
     */
    fun getTimePayloads(): List<ByteArray> = getPayloadsByType(BleConstants.TIME_HEAD)

    /**
     * Get all weather payloads.
     */
    fun getWeatherPayloads(): List<ByteArray> = getPayloadsByType(BleConstants.WEATHER_HEAD)

    /**
     * Get all notification payloads.
     */
    fun getNotificationPayloads(): List<ByteArray> = getPayloadsByType(BleConstants.NOTIFICATION_HEAD)

    /**
     * Clear all recorded data.
     */
    fun clear() {
        writtenPayloads.clear()
        rejectedPayloads.clear()
        connectAttempts = 0
        disconnectCount = 0
        shouldFailWrites = false
        disconnectAfterWrites = null
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _connectedDeviceAddress.value = null
    }

    /**
     * Check if a specific payload was written.
     */
    fun wasPayloadWritten(expected: ByteArray): Boolean {
        return writtenPayloads.any { it.contentEquals(expected) }
    }

    /**
     * Get the count of written payloads matching a predicate.
     */
    fun countPayloads(predicate: (ByteArray) -> Boolean): Int {
        return writtenPayloads.count(predicate)
    }
}
