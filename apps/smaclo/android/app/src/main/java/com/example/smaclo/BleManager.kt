package com.example.smaclo

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.smaclo.ble.BleConstants
import com.example.smaclo.ble.BlePayloadValidator
import com.example.smaclo.data.ConnectionStatus
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * BLE Manager for communicating with the smaclo display.
 *
 * Handles:
 * - BLE scanning with Service UUID filter
 * - GATT connection and service discovery
 * - Writes to the Write Characteristic
 * - Connection state management
 *
 * Uses the display's fixed protocol - no arbitrary BLE structures.
 */
@SuppressLint("MissingPermission")
class BleManager(private val context: Context) {
    private val bluetoothManager: BluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private val bleScanner = bluetoothAdapter?.bluetoothLeScanner

    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _connectedDeviceAddress = MutableStateFlow<String?>(null)
    val connectedDeviceAddress: StateFlow<String?> = _connectedDeviceAddress.asStateFlow()

    /** Reconnection callback - called when device reconnects. */
    var onReconnected: (() -> Unit)? = null

    /** Disconnection callback - called when connection is lost. */
    var onDisconnected: (() -> Unit)? = null

    /**
     * Check if BLE is available on this device.
     */
    fun isBleAvailable(): Boolean {
        return bluetoothAdapter != null && bleScanner != null
    }

    /**
     * Check if Bluetooth is enabled.
     */
    fun isBluetoothEnabled(): Boolean {
        return bluetoothAdapter?.isEnabled == true
    }

    /**
     * Scan for BLE displays advertising the smaclo Service UUID.
     *
     * @param serviceFilter When true, only devices advertising the smaclo Service
     * UUID are returned. When false, all advertising BLE devices are returned
     * (diagnostic fallback for devices that do not broadcast the UUID).
     * @return Flow of discovered display devices
     */
    @SuppressLint("MissingPermission")
    fun scanForDisplays(serviceFilter: Boolean = true): Flow<ScanResult> =
        callbackFlow {
            if (!isBleAvailable()) {
                close(IllegalStateException("BLE not available on this device"))
                return@callbackFlow
            }

            if (!isBluetoothEnabled()) {
                close(IllegalStateException("Bluetooth is not enabled"))
                return@callbackFlow
            }

            val filters =
                if (serviceFilter) {
                    listOf(
                        ScanFilter.Builder()
                            .setServiceUuid(android.os.ParcelUuid(BleConstants.SERVICE_UUID))
                            .build(),
                    )
                } else {
                    emptyList()
                }

            val scanSettings =
                ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()

            val scanCallback =
                object : ScanCallback() {
                    override fun onScanResult(
                        callbackType: Int,
                        result: ScanResult,
                    ) {
                        logScanResult(result, serviceFilter)
                        trySend(result)
                    }

                    override fun onBatchScanResults(results: MutableList<ScanResult>) {
                        results.forEach { result ->
                            logScanResult(result, serviceFilter)
                            trySend(result)
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        AppLogger.e(TAG, "BLE scan failed with error code: $errorCode")
                        close(IllegalStateException("BLE scan failed with error code: $errorCode"))
                    }
                }

            AppLogger.d(
                TAG,
                "Scan started (serviceFilter=$serviceFilter, " +
                    "serviceUuid=${BleConstants.SERVICE_UUID})",
            )

            // Always pass a filter list; an empty list means "no filtering"
            bleScanner?.startScan(filters, scanSettings, scanCallback)

            awaitClose {
                bleScanner?.stopScan(scanCallback)
                AppLogger.d(TAG, "Scan stopped")
            }
        }

    @SuppressLint("MissingPermission")
    private fun logScanResult(
        result: ScanResult,
        serviceFilter: Boolean,
    ) {
        val name =
            try {
                result.device.name ?: "<no name>"
            } catch (e: SecurityException) {
                "<name denied>"
            }
        val advertisedUuids =
            result.scanRecord?.serviceUuids
                ?.joinToString(prefix = "[", postfix = "]")
                ?: "[]"
        val rssi = result.rssi
        AppLogger.d(
            TAG,
            "Scan result: name=$name addr=${result.device.address} " +
                "rssi=$rssi uuids=$advertisedUuids filter=$serviceFilter",
        )
    }

    /**
     * Connect to a display by its MAC address.
     *
     * @param address The MAC address of the display to connect to
     * @throws Exception if connection fails
     */
    @SuppressLint("MissingPermission")
    suspend fun connect(address: String): Unit =
        suspendCancellableCoroutine { continuation ->
            if (!isBleAvailable()) {
                continuation.resumeWithException(IllegalStateException("BLE not available"))
                return@suspendCancellableCoroutine
            }

            AppLogger.logConnectionState(
                deviceAddress = address,
                fromState = _connectionStatus.value.name,
                toState = ConnectionStatus.RECONNECTING.name,
            )
            _connectionStatus.value = ConnectionStatus.RECONNECTING

            try {
                // Never overwrite a live GATT without releasing it first (004 FR-023)
                releaseGatt(bluetoothGatt)

                val device =
                    bluetoothAdapter?.getRemoteDevice(address)
                        ?: error("Cannot get device for address: $address")

                bluetoothGatt =
                    device.connectGatt(
                        context,
                        false,
                        object : BluetoothGattCallback() {
                            override fun onConnectionStateChange(
                                gatt: BluetoothGatt,
                                status: Int,
                                newState: Int,
                            ) {
                                when (newState) {
                                    BluetoothProfile.STATE_CONNECTED -> {
                                        AppLogger.i(TAG, "Connected to $address, discovering services")
                                        gatt.discoverServices()
                                    }
                                    BluetoothProfile.STATE_DISCONNECTED -> {
                                        AppLogger.w(TAG, "Disconnected from $address")
                                        releaseGatt(gatt)
                                        _connectionStatus.value = ConnectionStatus.DISCONNECTED
                                        _connectedDeviceAddress.value = null
                                        mainHandler.post { onDisconnected?.invoke() }

                                        if (continuation.isActive) {
                                            continuation.resumeWithException(
                                                IllegalStateException("Disconnected from device"),
                                            )
                                        }
                                    }
                                }
                            }

                            override fun onServicesDiscovered(
                                gatt: BluetoothGatt,
                                status: Int,
                            ) {
                                if (status == BluetoothGatt.GATT_SUCCESS) {
                                    val service = gatt.getService(BleConstants.SERVICE_UUID)
                                    if (service != null) {
                                        writeCharacteristic =
                                            service.getCharacteristic(BleConstants.WRITE_CHARACTERISTIC_UUID)

                                        if (writeCharacteristic != null) {
                                            AppLogger.i(TAG, "Services discovered, write characteristic found")
                                            _connectionStatus.value = ConnectionStatus.CONNECTED
                                            _connectedDeviceAddress.value = address

                                            if (continuation.isActive) {
                                                continuation.resume(Unit)
                                            }
                                        } else {
                                            val error =
                                                IllegalStateException(
                                                    "Write characteristic not found",
                                                )
                                            releaseGatt(gatt)
                                            if (continuation.isActive) {
                                                continuation.resumeWithException(error)
                                            }
                                        }
                                    } else {
                                        val error =
                                            IllegalStateException(
                                                "Service ${BleConstants.SERVICE_UUID} not found",
                                            )
                                        releaseGatt(gatt)
                                        if (continuation.isActive) {
                                            continuation.resumeWithException(error)
                                        }
                                    }
                                } else {
                                    val error =
                                        IllegalStateException(
                                            "Service discovery failed with status: $status",
                                        )
                                    releaseGatt(gatt)
                                    if (continuation.isActive) {
                                        continuation.resumeWithException(error)
                                    }
                                }
                            }

                            override fun onCharacteristicWrite(
                                gatt: BluetoothGatt,
                                characteristic: BluetoothGattCharacteristic,
                                status: Int,
                            ) {
                                // Complete the pending writeData continuation (field bug fix:
                                // without this every write ended in a spurious 5 s timeout).
                                val pending = pendingWriteContinuation
                                if (pending === null || !pending.isActive) {
                                    return
                                }
                                pendingWriteContinuation = null
                                if (status == BluetoothGatt.GATT_SUCCESS) {
                                    pending.resume(Unit)
                                } else {
                                    pending.resumeWithException(
                                        IllegalStateException("BLE write failed with status $status"),
                                    )
                                }
                            }
                        },
                        BluetoothDevice.TRANSPORT_LE,
                    )

                // Timeout after 10 seconds
                mainHandler.postDelayed({
                    if (continuation.isActive && _connectionStatus.value != ConnectionStatus.CONNECTED) {
                        disconnect()
                        continuation.resumeWithException(
                            IllegalStateException("Connection timeout"),
                        )
                    }
                }, CONNECTION_TIMEOUT_MS)
            } catch (e: Exception) {
                AppLogger.e(TAG, "Failed to connect to $address", e)
                releaseGatt(bluetoothGatt)
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                continuation.resumeWithException(e)
            }
        }

    /**
     * Write data to the display's Write Characteristic.
     *
     * Writes are serialized through [writeMutex]: the GATT stack accepts only one
     * outstanding write per connection, so concurrent callers (notification transfer,
     * time sync, weather) queue up instead of overwriting each other's continuation.
     *
     * @param payload The raw payload bytes to write
     * @throws Exception if write fails
     */
    @SuppressLint("MissingPermission")
    suspend fun writeData(payload: ByteArray) {
        writeMutex.withLock {
            performWrite(payload)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun performWrite(payload: ByteArray): Unit =
        suspendCancellableCoroutine { continuation ->
            val gatt = bluetoothGatt
            val characteristic = writeCharacteristic

            if (gatt == null || characteristic == null) {
                continuation.resumeWithException(
                    IllegalStateException("Not connected to a display"),
                )
                return@suspendCancellableCoroutine
            }

            // Validate payload before writing
            try {
                BlePayloadValidator.validatePayload(payload)
            } catch (e: Exception) {
                AppLogger.e(TAG, "Payload validation failed", e)
                continuation.resumeWithException(e)
                return@suspendCancellableCoroutine
            }

            characteristic.value = payload
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE

            val result = gatt.writeCharacteristic(characteristic)

            if (result == false) {
                continuation.resumeWithException(
                    IllegalStateException("Failed to initiate BLE write"),
                )
                return@suspendCancellableCoroutine
            }

            // Store continuation for the write callback
            pendingWriteContinuation = continuation

            // Timeout after 5 seconds
            mainHandler.postDelayed({
                if (pendingWriteContinuation === continuation && continuation.isActive) {
                    pendingWriteContinuation = null
                    continuation.resumeWithException(
                        IllegalStateException("BLE write timeout"),
                    )
                }
            }, WRITE_TIMEOUT_MS)
        }

    private var pendingWriteContinuation: kotlinx.coroutines.CancellableContinuation<Unit>? = null

    /** Serializes GATT writes (one outstanding write per connection). */
    private val writeMutex = Mutex()

    /**
     * Disconnect from the current display.
     */
    fun disconnect() {
        releaseGatt(bluetoothGatt)
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _connectedDeviceAddress.value = null
    }

    /**
     * Disconnect + close a GATT client and drop the cached references when it
     * is the current one (004 FR-023). Idempotent; safe on any exit path.
     */
    @SuppressLint("MissingPermission")
    private fun releaseGatt(gatt: BluetoothGatt?) {
        if (gatt == null) return
        try {
            gatt.disconnect()
        } catch (e: Exception) {
            AppLogger.w(TAG, "GATT disconnect failed (ignored): ${e.message}")
        }
        try {
            gatt.close()
        } catch (e: Exception) {
            AppLogger.w(TAG, "GATT close failed (ignored): ${e.message}")
        }
        if (bluetoothGatt === gatt) {
            bluetoothGatt = null
            writeCharacteristic = null
        }
    }

    /**
     * Clean up resources.
     */
    fun cleanup() {
        disconnect()
    }

    companion object {
        private const val TAG = "BleManager"
        private const val CONNECTION_TIMEOUT_MS = 10_000L
        private const val WRITE_TIMEOUT_MS = 5_000L
    }
}
