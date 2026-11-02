package com.example.smaclo

import com.example.smaclo.log.AppLogger

/**
 * Adapter that wraps BleManager to implement TimeSyncManager.BleTransport.
 *
 * This allows TimeSyncManager to work with the real BLE hardware through BleManager
 * while remaining testable with FakeBleTransport.
 */
class BleManagerTransportAdapter(
    private val bleManager: BleManager,
) : TimeSyncManager.BleTransport {
    override suspend fun writeData(payload: ByteArray) {
        try {
            bleManager.writeData(payload)
        } catch (e: Exception) {
            AppLogger.e(TAG, "BLE write failed", e)
            throw e
        }
    }

    companion object {
        private const val TAG = "BleTransportAdapter"
    }
}
