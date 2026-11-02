package com.example.smaclo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.smaclo.connection.AutoConnectPolicy
import com.example.smaclo.data.AppSettings
import com.example.smaclo.data.ConnectionStatus
import com.example.smaclo.data.WeatherCondition
import com.example.smaclo.databinding.ActivityMainBinding
import com.example.smaclo.log.AppLogger
import com.example.smaclo.schedule.SyncScheduler
import com.example.smaclo.service.NotificationTransferService
import com.example.smaclo.service.SyncForegroundService
import com.example.smaclo.service.TransferBus
import com.example.smaclo.settings.SettingsActivity
import com.example.smaclo.weather.WeatherApiKey
import com.example.smaclo.weather.WeatherApiKeyDialog
import com.example.smaclo.weather.WeatherLocationProvider
import com.example.smaclo.weather.WeatherRepository
import com.example.smaclo.weather.createWeatherApi
import com.example.smaclo.workbench.WorkbenchActivity
import com.google.android.material.navigation.NavigationBarView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Suppress("TooManyFunctions") // UI controller: wiring + card renderers sit at the detekt threshold
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var bleManager: BleManager
    private lateinit var appSettings: AppSettings
    private lateinit var syncScheduler: SyncScheduler
    private lateinit var timeSyncManager: TimeSyncManager
    private lateinit var weatherManager: WeatherManager
    private var scanJob: Job? = null

    /** Transport wrapper published to [TransferBus] at the two connect sites (T003). */
    private val bleTransport =
        object : NotificationTransferService.BleTransport {
            override suspend fun writeData(payload: ByteArray) {
                bleManager.writeData(payload)
            }

            override val isConnected: Boolean
                get() = bleManager.connectionStatus.value == ConnectionStatus.CONNECTED
        }

    private val requiredPermissions: Array<String>
        get() =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            } else {
                arrayOf(
                    Manifest.permission.BLUETOOTH,
                    Manifest.permission.BLUETOOTH_ADMIN,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            }

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { permissions ->
            val allGranted = permissions.values.all { it }
            if (allGranted) {
                AppLogger.i(TAG, "All permissions granted")
                onPermissionsGranted()
            } else {
                AppLogger.w(TAG, "Some permissions denied")
                showPermissionRationale()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bleManager = BleManager(this)
        appSettings = AppSettings(this)
        syncScheduler = SyncScheduler(this)
        timeSyncManager = TimeSyncManager(BleManagerTransportAdapter(bleManager))
        weatherManager =
            WeatherManager(
                dataSource =
                    WeatherRepository(
                        api = createWeatherApi(),
                        apiKeyProvider = { resolveWeatherApiKey() },
                    ),
                transport =
                    object : WeatherManager.BleTransport {
                        override suspend fun writeData(payload: ByteArray) {
                            bleManager.writeData(payload)
                        }
                    },
                intervalHoursProvider = { appSettings.weatherUpdateIntervalHours },
                hasLocationPermission = { WeatherLocationProvider.hasLocationPermission(this@MainActivity) },
                currentLocation = { WeatherLocationProvider.getCurrentLocation(this@MainActivity) },
            )

        setupUI()
        observeConnectionStatus()
        observeWeatherStatus()
        observeLastSync()
        checkPermissions()
    }

    override fun onDestroy() {
        super.onDestroy()
        scanJob?.cancel()
        TransferBus.clear(bleTransport)
        bleManager.cleanup()
    }

    override fun onResume() {
        super.onResume()
        // Returning via BACK from a tab leaves this screen's selection stale
        // (tabs open with REORDER_TO_FRONT); snap back without re-navigating.
        if (binding.bottomNav.root.selectedItemId != R.id.nav_home) {
            binding.bottomNav.root.setOnItemSelectedListener(null)
            binding.bottomNav.root.selectedItemId = R.id.nav_home
            binding.bottomNav.root.setOnItemSelectedListener(navListener)
        }
    }

    /** Bottom-nav tab selection (003 FR-018): other tabs open without duplicates. */
    private val navListener =
        NavigationBarView.OnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_notifications -> {
                    openTab(WorkbenchActivity::class.java)
                    true
                }
                R.id.nav_logs -> {
                    openTab(LogActivity::class.java)
                    true
                }
                else -> false
            }
        }

    /** Bring the target screen forward without stacking a duplicate instance. */
    private fun openTab(target: Class<*>) {
        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun setupUI() {
        binding.btnSyncNow.setOnClickListener {
            performSync()
        }

        binding.btnGrantPermissions.setOnClickListener {
            requestPermissions()
        }

        binding.btnScanDevices.setOnClickListener {
            startDeviceScan()
        }

        binding.btnDisconnect.setOnClickListener {
            disconnectDisplay()
        }

        binding.bottomNav.root.setOnItemSelectedListener(navListener)

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnWeatherApiKey.setOnClickListener {
            WeatherApiKeyDialog.show(
                context = this,
                statusView = binding.tvWeatherApiKeyStatus,
                storedKey = appSettings.openWeatherMapApiKey,
                isConfigured = { resolveWeatherApiKey() != null },
                onSave = { normalized ->
                    appSettings.openWeatherMapApiKey = normalized
                    AppLogger.i(TAG, "OpenWeatherMap API key saved (configured=${normalized != null})")
                },
                onClear = {
                    appSettings.openWeatherMapApiKey = null
                    AppLogger.i(TAG, "OpenWeatherMap API key cleared")
                },
            )
        }

        binding.tvWeatherApiKeyStatus.setText(
            WeatherApiKeyDialog.statusMessageId(resolveWeatherApiKey() != null),
        )

        // Display paired address if available
        appSettings.pairedDisplayAddress?.let { address ->
            binding.tvDisplayAddress.text = getString(R.string.paired_display_address) + ": $address"
        }
    }

    /**
     * Scan for BLE displays advertising the smaclo service and show a picker dialog.
     * Selecting a device persists the MAC address and connects immediately.
     * A neutral "All devices" button re-scans without the Service UUID filter,
     * for devices that do not broadcast the UUID in their advertisement.
     */
    @SuppressLint("MissingPermission")
    private fun startDeviceScan() {
        if (!bleManager.isBleAvailable()) {
            Toast.makeText(this, R.string.error_ble_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        if (!bleManager.isBluetoothEnabled()) {
            Toast.makeText(this, R.string.bluetooth_disabled, Toast.LENGTH_SHORT).show()
            return
        }

        // Stop any previous scan
        scanJob?.cancel()

        val foundAddresses = ArrayList<String>()
        val items = ArrayList<String>()
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)

        val dialog =
            AlertDialog.Builder(this)
                .setTitle(R.string.scanning_for_display)
                .setAdapter(adapter) { _, which ->
                    val address = foundAddresses[which]
                    onDeviceSelected(address)
                }
                .setPositiveButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.scan_all_devices, null)
                .create()

        dialog.setOnDismissListener { scanJob?.cancel() }
        dialog.show()

        // Neutral button restarts the scan without the Service UUID filter,
        // without dismissing the dialog.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            foundAddresses.clear()
            items.clear()
            adapter.notifyDataSetChanged()
            binding.btnScanDevices.isEnabled = false
            launchDeviceScan(serviceFilter = false, foundAddresses, items, adapter, dialog)
        }

        binding.btnScanDevices.isEnabled = false
        launchDeviceScan(serviceFilter = true, foundAddresses, items, adapter, dialog)
    }

    private fun launchDeviceScan(
        serviceFilter: Boolean,
        foundAddresses: ArrayList<String>,
        items: ArrayList<String>,
        adapter: ArrayAdapter<String>,
        dialog: AlertDialog,
    ) {
        scanJob?.cancel()
        scanJob =
            lifecycleScope.launch {
                try {
                    bleManager.scanForDisplays(serviceFilter = serviceFilter).collect { result ->
                        val address = result.device.address ?: return@collect
                        if (address in foundAddresses) return@collect

                        val name =
                            try {
                                result.device.name ?: getString(R.string.unknown_device)
                            } catch (e: SecurityException) {
                                getString(R.string.unknown_device)
                            }

                        foundAddresses.add(address)
                        items.add("$name\n$address")
                        adapter.notifyDataSetChanged()
                    }
                } catch (e: Exception) {
                    AppLogger.e(TAG, "BLE scan failed", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.scan_failed) + ": ${e.message}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                } finally {
                    // NonCancellable: an outside-tap dismissal cancels this
                    // job, and a plain withContext would throw before the
                    // re-enable ran, leaving Select stuck disabled (004 FR-024).
                    withContext(NonCancellable + Dispatchers.Main) {
                        // Re-enable per connection state: stay disabled when a
                        // display is already CONNECTED (field bug fix).
                        binding.btnScanDevices.isEnabled =
                            ScanButtonState.isEnabled(
                                status = bleManager.connectionStatus.value,
                                scanning = false,
                            )
                        if (dialog.isShowing) {
                            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = true
                        }
                    }
                }
            }
    }

    /** Persist the selected display and connect to it immediately. */
    private fun onDeviceSelected(address: String) {
        scanJob?.cancel()

        appSettings.pairedDisplayAddress = address
        // 003 FR-011: explicit device selection re-enables auto-connect
        if (appSettings.autoConnectSuspended) {
            appSettings.autoConnectSuspended = false
            AppLogger.i(TAG, "Auto-connect re-enabled (device selection)")
        }
        binding.tvDisplayAddress.text = getString(R.string.paired_display_address) + ": $address"
        AppLogger.i(TAG, "Paired display: $address")

        lifecycleScope.launch {
            try {
                bleManager.connect(address)
                AppLogger.i(TAG, "Connected to $address")
                TransferBus.publish(bleTransport)
                Toast.makeText(
                    this@MainActivity,
                    R.string.display_connected,
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: Exception) {
                AppLogger.e(TAG, "Connect failed for $address", e)
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.display_connect_failed, e.message ?: "unknown"),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun observeConnectionStatus() {
        lifecycleScope.launch {
            bleManager.connectionStatus.collectLatest { status ->
                updateConnectionStatusUI(status)
            }
        }
    }

    /**
     * Observe weather status and reflect it in the UI (T054).
     */
    private fun observeWeatherStatus() {
        lifecycleScope.launch {
            weatherManager.status.collectLatest { status ->
                updateWeatherStatusUI(status)
            }
        }
    }

    /**
     * Observe the last sync records (one slot per kind, 005 FR-029) and
     * render the Home last-sync block (004 FR-025).
     */
    private fun observeLastSync() {
        lifecycleScope.launch {
            val records =
                combine(LastSyncTracker.time, LastSyncTracker.weather) { time, weather ->
                    time to weather
                }
            records.collectLatest { (time, weather) ->
                val lines =
                    listOfNotNull(
                        time?.let { formatLastSyncLine(it) },
                        weather?.let { formatLastSyncLine(it) },
                    )
                if (lines.isEmpty()) {
                    binding.tvLastSync.visibility = View.GONE
                } else {
                    binding.tvLastSync.text = lines.joinToString("\n")
                    binding.tvLastSync.visibility = View.VISIBLE
                }
            }
        }
    }

    /** `HH:mm · <kind>[ failed] · <detail>` for one last-sync record. */
    private fun formatLastSyncLine(record: LastSyncRecord): String {
        val time =
            record.at
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        val kindLabel =
            getString(
                when (record.kind) {
                    LastSyncRecord.Kind.TIME -> R.string.last_sync_time
                    LastSyncRecord.Kind.WEATHER -> R.string.last_sync_weather
                },
            )
        val outcome =
            if (record.success) {
                kindLabel
            } else {
                "$kindLabel ${getString(R.string.last_sync_failed)}"
            }
        return getString(R.string.last_sync_line, time, outcome, record.detail)
    }

    /**
     * Update the weather card and the stale indicator (T054).
     */
    private fun updateWeatherStatusUI(status: WeatherStatus) {
        val info =
            when {
                status.temperature != null && status.condition != null -> {
                    val label = formatCondition(status.condition)
                    val location = status.location.orEmpty()
                    val updated =
                        status.lastUpdated?.let { instant ->
                            " · " +
                                instant.atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("HH:mm"))
                        }.orEmpty()
                    if (location.isNotEmpty()) {
                        "${status.temperature}°C · $label · $location$updated"
                    } else {
                        "${status.temperature}°C · $label$updated"
                    }
                }
                status.lastError != null -> {
                    getString(R.string.error_weather_api) + ": " + status.lastError
                }
                else -> {
                    getString(R.string.weather_not_available)
                }
            }

        binding.tvWeatherInfo.text = info
        binding.tvWeatherStaleIndicator.visibility =
            if (status.stale) View.VISIBLE else View.GONE

        // 003 FR-013: last transmitted content (decoded line + wire hex)
        binding.tvWeatherSent.text =
            status.sentSummaryLine?.let { getString(R.string.weather_sent_line, it) }
        binding.tvWeatherSent.visibility =
            if (status.sentSummaryLine != null) View.VISIBLE else View.GONE
        binding.tvWeatherPayloadHex.text = status.sentPayloadHex
        binding.tvWeatherPayloadHex.visibility =
            if (status.sentPayloadHex != null) View.VISIBLE else View.GONE

        val sentLatitude = status.sentLatitude
        val sentLongitude = status.sentLongitude
        binding.tvWeatherCoords.text =
            when {
                sentLatitude != null && sentLongitude != null ->
                    getString(
                        R.string.weather_sent_coords,
                        String.format(Locale.ROOT, "%.2f, %.2f", sentLatitude, sentLongitude),
                    )
                status.sentSummaryLine != null -> getString(R.string.weather_no_coords)
                else -> null
            }
        binding.tvWeatherCoords.visibility =
            if (binding.tvWeatherCoords.text != null) View.VISIBLE else View.GONE
    }

    private fun formatCondition(condition: WeatherCondition): String {
        return condition.name
            .lowercase()
            .replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
    }

    /**
     * Resolve the OpenWeatherMap API key from settings or the built-in default
     * (FR-009; rules shared with SyncAlarmReceiver via [WeatherApiKey]).
     * Returns null when unconfigured (weather fetch is then skipped with an error).
     */
    private fun resolveWeatherApiKey(): String? =
        WeatherApiKey.resolve(
            stored = appSettings.openWeatherMapApiKey,
            builtIn = getString(R.string.openweathermap_api_key),
        )

    private fun updateConnectionStatusUI(status: ConnectionStatus) {
        val (statusText, colorRes) =
            when (status) {
                ConnectionStatus.DISCONNECTED -> {
                    getString(R.string.connection_status_disconnected) to
                        ContextCompat.getColor(this, R.color.smaclo_status_disconnected)
                }
                ConnectionStatus.CONNECTED -> {
                    getString(R.string.connection_status_connected) to
                        ContextCompat.getColor(this, R.color.smaclo_status_connected)
                }
                ConnectionStatus.RECONNECTING -> {
                    getString(R.string.connection_status_connecting) to
                        ContextCompat.getColor(this, R.color.smaclo_status_connecting)
                }
            }

        binding.tvConnectionStatus.text = statusText
        binding.viewStatusIndicator.background.setTint(colorRes)

        // Select/scan button: enabled only when fully disconnected (not while
        // CONNECTED/RECONNECTING, and not while a scan is running).
        binding.btnScanDevices.isEnabled =
            ScanButtonState.isEnabled(status, scanning = scanJob?.isActive == true)

        // Disconnect action: offered while there is a connection to release (003 FR-011)
        binding.btnDisconnect.visibility =
            if (AutoConnectPolicy.disconnectActionAvailable(status)) View.VISIBLE else View.GONE
    }

    /**
     * Manual disconnect (003 FR-011): suspends auto-connect, releases both
     * GATT links (this activity's and the foreground service's), and drops the
     * published transport so nothing transfers silently in the background.
     */
    private fun disconnectDisplay() {
        if (!AutoConnectPolicy.disconnectActionAvailable(bleManager.connectionStatus.value)) {
            return
        }
        AppLogger.i(TAG, "Manual disconnect requested - suspending auto-connect")
        appSettings.autoConnectSuspended = true
        bleManager.disconnect()
        TransferBus.clear(bleTransport)
        SyncForegroundService.current?.let { service ->
            service.releaseConnection()
            service.stopSelf()
        }
        Toast.makeText(this, R.string.display_disconnected_manual, Toast.LENGTH_SHORT).show()
    }

    private fun checkPermissions() {
        val missingPermissions =
            requiredPermissions.filter { permission ->
                ContextCompat.checkSelfPermission(this, permission) !=
                    PackageManager.PERMISSION_GRANTED
            }

        if (missingPermissions.isEmpty()) {
            onPermissionsGranted()
        } else {
            binding.btnGrantPermissions.visibility = View.VISIBLE
            showPermissionRationale()
        }
    }

    private fun requestPermissions() {
        permissionLauncher.launch(requiredPermissions)
    }

    private fun showPermissionRationale() {
        binding.btnGrantPermissions.visibility = View.VISIBLE
    }

    private fun onPermissionsGranted() {
        binding.btnGrantPermissions.visibility = View.GONE

        // Start foreground service for BLE sync
        startForegroundService()

        // Schedule periodic time sync (10-minute default)
        syncScheduler.scheduleTimeSync()

        // Schedule periodic weather updates (6-hour default, T051)
        syncScheduler.scheduleWeatherUpdate()

        // Perform immediate time sync on startup (T027)
        performSync()
    }

    private fun startForegroundService() {
        val serviceIntent = Intent(this, SyncForegroundService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    private fun performSync() {
        lifecycleScope.launch {
            try {
                val address = appSettings.pairedDisplayAddress
                if (address == null) {
                    AppLogger.w(TAG, "No display paired, skipping sync")
                    return@launch
                }

                AppLogger.i(TAG, "Manual sync triggered")

                // 003 FR-011: Sync now is an explicit reconnect; suspend lifts
                if (appSettings.autoConnectSuspended) {
                    appSettings.autoConnectSuspended = false
                    AppLogger.i(TAG, "Auto-connect re-enabled (manual sync)")
                }

                // Service reconnects too (publishes transport, drains queue)
                startForegroundService()

                bleManager.connect(address)
                TransferBus.publish(bleTransport)

                val result = timeSyncManager.syncNow()

                result.onSuccess {
                    AppLogger.i(TAG, "Time sync successful")
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.TIME,
                            success = true,
                            detail = it.timestamp.toString(),
                            at = Instant.now(),
                        ),
                    )
                    Toast.makeText(
                        this@MainActivity,
                        "Time synced successfully",
                        Toast.LENGTH_SHORT,
                    ).show()
                }

                result.onFailure { error ->
                    AppLogger.e(TAG, "Sync failed", error)
                    LastSyncTracker.record(
                        LastSyncRecord(
                            kind = LastSyncRecord.Kind.TIME,
                            success = false,
                            detail = error.message ?: error.toString(),
                            at = Instant.now(),
                        ),
                    )
                    Toast.makeText(
                        this@MainActivity,
                        "Sync failed: ${error.message}",
                        Toast.LENGTH_SHORT,
                    ).show()
                }

                // Manual weather update trigger (US3)
                performWeatherUpdate()
            } catch (e: Exception) {
                AppLogger.e(TAG, "Sync failed", e)
                LastSyncTracker.record(
                    LastSyncRecord(
                        kind = LastSyncRecord.Kind.TIME,
                        success = false,
                        detail = e.message ?: e.toString(),
                        at = Instant.now(),
                    ),
                )
                Toast.makeText(
                    this@MainActivity,
                    "Sync failed: ${e.message}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    /**
     * Fetch and transmit weather (manual trigger; periodic trigger uses SyncScheduler).
     */
    private suspend fun performWeatherUpdate() {
        if (resolveWeatherApiKey() == null) {
            AppLogger.w(TAG, "Weather update skipped: OpenWeatherMap API key not configured")
            return
        }

        val result = weatherManager.updateWeather()
        result.onSuccess { updateResult ->
            AppLogger.i(
                TAG,
                "Weather update ${if (updateResult.stale) "stale" else "fresh"}: " +
                    "${updateResult.weather.temperature}°C",
            )
            LastSyncTracker.record(
                LastSyncRecord(
                    kind = LastSyncRecord.Kind.WEATHER,
                    success = true,
                    detail = "${updateResult.weather.temperature}°C ${formatCondition(updateResult.weather.conditions)}",
                    at = Instant.now(),
                ),
            )
        }
        result.onFailure { error ->
            AppLogger.e(TAG, "Weather update failed", error)
            LastSyncTracker.record(
                LastSyncRecord(
                    kind = LastSyncRecord.Kind.WEATHER,
                    success = false,
                    detail = error.message ?: error.toString(),
                    at = Instant.now(),
                ),
            )
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
