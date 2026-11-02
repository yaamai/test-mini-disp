package com.example.smaclo

import com.example.smaclo.ble.WeatherCommandEncoder
import com.example.smaclo.ble.WeatherPayloadFormatter
import com.example.smaclo.data.WeatherCondition
import com.example.smaclo.data.WeatherData
import com.example.smaclo.log.AppLogger
import com.example.smaclo.weather.LocationFix
import com.example.smaclo.weather.LocationObfuscator
import com.example.smaclo.weather.WeatherDataSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.util.Locale

/**
 * Result of a weather update operation.
 *
 * @property weather The weather data backing this result
 * @property payload The 7-byte payload transmitted (or re-transmitted) to the display
 * @property stale True when this payload was re-sent from cache after a fetch error
 */
class WeatherUpdateResult(
    val weather: WeatherData,
    val payload: ByteArray,
    val stale: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WeatherUpdateResult) return false
        return stale == other.stale &&
            weather == other.weather &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = weather.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + stale.hashCode()
        return result
    }
}

/**
 * Snapshot of the latest weather state for UI display (T054, 003 FR-013/FR-014).
 *
 * @property sentSummaryLine Decoded line of the last transmitted payload (`21°C · Clear (code 0x0000)`)
 * @property sentPayloadHex Hex of the last transmitted (or stale re-sent) 7-byte payload
 * @property sentLatitude Rounded latitude actually sent to OpenWeatherMap (null = no fix)
 * @property sentLongitude Rounded longitude actually sent to OpenWeatherMap (null = no fix)
 */
data class WeatherStatus(
    val temperature: Int? = null,
    val condition: WeatherCondition? = null,
    val location: String? = null,
    val lastUpdated: Instant? = null,
    val stale: Boolean = false,
    val lastError: String? = null,
    val sentSummaryLine: String? = null,
    val sentPayloadHex: String? = null,
    val sentLatitude: Double? = null,
    val sentLongitude: Double? = null,
)

/**
 * Manages periodic weather updates to the BLE display.
 *
 * Responsibilities (T050):
 * - Schedule updates at the 6-hour default (via SyncScheduler, T051)
 * - Encode and write weather payloads through [BleTransport]
 * - On API error, re-send the last successful payload flagged as stale (spec.md edge case)
 *
 * Also performs location permission verification before fetching (T052)
 * and logs API errors, stale fallbacks and the transmitted hex payload (T053).
 *
 * @param dataSource Weather data source (repository or fake)
 * @param transport BLE transport for payload writes
 * @param encoder Payload encoder (injectable for tests)
 * @param intervalHoursProvider Update interval in hours (default 6)
 * @param hasLocationPermission Verifies location permission is granted (T052)
 * @param currentLocation Provides the current location fix when available (T052)
 * @param clock Time source (injectable for tests)
 */
class WeatherManager(
    private val dataSource: WeatherDataSource,
    private val transport: BleTransport,
    private val encoder: WeatherCommandEncoder = WeatherCommandEncoder(),
    private val intervalHoursProvider: () -> Int = { DEFAULT_INTERVAL_HOURS },
    private val hasLocationPermission: () -> Boolean,
    private val currentLocation: () -> LocationFix? = { null },
    private val clock: () -> Instant = { Instant.now() },
) {
    /** Last payload successfully transmitted (used for stale fallback). */
    private var lastSuccessfulPayload: ByteArray? = null

    /** Time of the last successful weather fetch. */
    private var lastFetchTime: Instant? = null

    /** Whether the last transmitted payload is stale (cached re-send). */
    private var staleFlag: Boolean = false

    /** Rounded fix actually used for the last fetch (003 FR-014; null = city fallback). */
    private var lastSentFix: LocationFix? = null

    private val _status = MutableStateFlow(WeatherStatus())
    val status: StateFlow<WeatherStatus> = _status.asStateFlow()

    /**
     * Fetch weather, encode it and transmit it to the display.
     *
     * Flow:
     * 1. Verify location permission (T052); fetch fails when missing
     * 2. Fetch current weather from the data source
     * 3. Validate the temperature range before transmission (T043)
     * 4. Encode the 7-byte payload and write it through the transport
     * 5. On fetch error: re-send the cached payload flagged as stale
     *
     * @return Result with the transmitted payload, or failure when nothing could be sent
     */
    suspend fun updateWeather(): Result<WeatherUpdateResult> {
        AppLogger.d(TAG, "Weather update started")

        val fetchResult = fetchWeatherData()

        if (fetchResult.isSuccess) {
            val weather = fetchResult.getOrNull()!!
            return transmitFresh(weather)
        }

        val error = fetchResult.exceptionOrNull()!!
        AppLogger.w(TAG, "Weather fetch failed, attempting stale fallback", error)

        // Stale fallback: re-send the last successful payload (spec.md edge case)
        val cached = lastSuccessfulPayload
        val cachedWeather = dataSource.lastSuccessfulWeather()
        if (cached == null || cachedWeather == null) {
            _status.value = _status.value.copy(lastError = error.message)
            return Result.failure(error)
        }

        return try {
            transport.writeData(cached)
            staleFlag = true

            AppLogger.w(
                TAG,
                "Stale weather payload re-sent: ${cached.toHex()} (fetch error: ${error.message})",
            )
            AppLogger.logBleOperation(
                operation = "WEATHER_STALE",
                payload = cached,
                success = true,
                errorMessage = error.message,
            )

            // 003 FR-013: the card reports the re-sent payload; coordinates keep
            // pointing at the fetch that produced this cached payload.
            val staleRendered = runCatching { WeatherPayloadFormatter.format(cached) }.getOrNull()
            _status.value =
                _status.value.copy(
                    stale = true,
                    lastError = error.message,
                    sentSummaryLine = staleRendered?.summaryLine ?: _status.value.sentSummaryLine,
                    sentPayloadHex = cached.toHex(),
                )
            Result.success(WeatherUpdateResult(cachedWeather, cached, stale = true))
        } catch (e: Exception) {
            AppLogger.e(TAG, "Stale weather re-send failed", e)
            _status.value = _status.value.copy(lastError = e.message)
            Result.failure(e)
        }
    }

    /**
     * Whether an update is due based on the configured interval.
     *
     * @param now Current time (defaults to [clock])
     * @return true when no fetch has happened yet or the interval has elapsed
     */
    fun isDue(now: Instant = clock()): Boolean {
        val last = lastFetchTime ?: return true
        val intervalMs = intervalHoursProvider() * 60L * 60L * 1000L
        return now.toEpochMilli() - last.toEpochMilli() >= intervalMs
    }

    /**
     * The configured update interval in hours (default 6, FR-006).
     */
    fun getDefaultIntervalHours(): Int = intervalHoursProvider()

    /**
     * Whether the most recently transmitted payload is stale.
     */
    fun isStale(): Boolean = staleFlag

    /**
     * Time of the last successful weather fetch (null before the first success).
     */
    fun lastFetchTime(): Instant? = lastFetchTime

    /**
     * Fetch weather from the data source with location verification (T052).
     */
    private suspend fun fetchWeatherData(): Result<WeatherData> {
        // T052: verify location permission before location-based fetch
        if (!hasLocationPermission()) {
            AppLogger.w(TAG, "Location permission not granted; weather fetch skipped")
            return Result.failure(SecurityException("Location permission not granted"))
        }

        val fix = currentLocation()
        return if (fix != null) {
            // 003 FR-014: obfuscate before the query; the rounded values are what
            // the weather card reports as the sent coordinates.
            val rounded = LocationObfuscator.round(fix)
            lastSentFix = rounded
            dataSource.fetchWeather(latitude = rounded.latitude, longitude = rounded.longitude)
        } else {
            lastSentFix = null
            AppLogger.d(TAG, "No location fix available, fetching without coordinates")
            dataSource.fetchWeather()
        }
    }

    /**
     * Validate, encode and transmit fresh weather data.
     */
    private suspend fun transmitFresh(weather: WeatherData): Result<WeatherUpdateResult> {
        // T043: reject out-of-range temperatures before transmission
        if (weather.temperature !in WeatherCommandEncoder.MIN_TEMPERATURE..WeatherCommandEncoder.MAX_TEMPERATURE) {
            val message = "Temperature ${weather.temperature}°C rejected: outside valid range"
            AppLogger.e(TAG, message)
            _status.value = _status.value.copy(lastError = message)
            return Result.failure(IllegalArgumentException(message))
        }

        val payload =
            try {
                encoder.encode(weather)
            } catch (e: Exception) {
                AppLogger.e(TAG, "Weather encoding failed", e)
                _status.value = _status.value.copy(lastError = e.message)
                return Result.failure(e)
            }

        // 003 FR-013: decoded line for the weather card (payload is always 7 bytes here)
        val rendered = runCatching { WeatherPayloadFormatter.format(payload) }.getOrNull()

        return try {
            transport.writeData(payload)

            lastSuccessfulPayload = payload
            lastFetchTime = clock()
            staleFlag = false

            AppLogger.i(
                TAG,
                "Weather transmitted: ${weather.temperature}°C ${weather.conditions} " +
                    "location=${weather.location} payload=${payload.toHex()}",
            )
            AppLogger.logBleOperation(
                operation = "WEATHER_UPDATE",
                payload = payload,
                success = true,
            )

            _status.value =
                WeatherStatus(
                    temperature = weather.temperature,
                    condition = weather.conditions,
                    location = weather.location,
                    lastUpdated = lastFetchTime,
                    stale = false,
                    lastError = null,
                    sentSummaryLine = rendered?.summaryLine,
                    sentPayloadHex = payload.toHex(),
                    sentLatitude = lastSentFix?.latitude,
                    sentLongitude = lastSentFix?.longitude,
                )

            Result.success(WeatherUpdateResult(weather, payload, stale = false))
        } catch (e: Exception) {
            AppLogger.e(TAG, "Weather payload write failed", e)
            AppLogger.logBleOperation(
                operation = "WEATHER_UPDATE",
                payload = payload,
                success = false,
                errorMessage = e.message,
            )
            _status.value = _status.value.copy(lastError = e.message)
            Result.failure(e)
        }
    }

    private fun ByteArray.toHex(): String = joinToString(separator = " ") { byte -> String.format(Locale.ROOT, "%02X", byte) }

    /**
     * Transport interface for BLE weather writes.
     * Allows injecting either real BleManager or FakeBleTransport for testing.
     */
    interface BleTransport {
        suspend fun writeData(payload: ByteArray)
    }

    companion object {
        private const val TAG = "WeatherManager"

        /** Default weather update interval: 6 hours (FR-006). */
        const val DEFAULT_INTERVAL_HOURS = 6
    }
}
