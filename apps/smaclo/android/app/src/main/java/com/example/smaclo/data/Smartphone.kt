package com.example.smaclo.data

import java.time.Instant
import java.util.UUID

/**
 * Represents the Android smartphone running the smaclo app.
 *
 * Primary entity representing the Android device that initiates BLE communication,
 * provides time, notification, and weather data.
 */
data class Smartphone(
    val id: UUID,
    val model: String? = null,
    val osVersion: String,
    val bleStatus: BleStatus = BleStatus.DISCONNECTED,
    val lastSync: Instant? = null,
    val permissions: PermissionState = PermissionState(),
    val bleServiceUuid: String = BLE_SERVICE_UUID,
    val bleWriteCharacteristicUuid: String = BLE_WRITE_CHARACTERISTIC_UUID,
) {
    companion object {
        const val BLE_SERVICE_UUID = "BF400001-DFE4-4CE7-AC84-75737BE65351"
        const val BLE_WRITE_CHARACTERISTIC_UUID = "BF400002-DFE4-4CE7-AC84-75737BE65351"
    }
}

/**
 * BLE connection status for the smartphone.
 */
enum class BleStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR,
}

/**
 * Required permissions state for the smartphone.
 */
data class PermissionState(
    val location: Boolean = false,
    val bluetooth: Boolean = false,
    val notifications: Boolean = false,
) {
    /** Check if all required permissions are granted. */
    val allGranted: Boolean
        get() = location && bluetooth && notifications
}
