package com.example.smaclo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.smaclo.data.WeatherCondition
import com.example.smaclo.data.WeatherData
import com.example.smaclo.weather.LocationFix
import com.example.smaclo.weather.WeatherDataSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant

/**
 * Integration test for the weather update flow (T044).
 *
 * Asserts that:
 * - A 7-byte weather payload is written after a manual trigger
 * - A 7-byte weather payload is written after the configured interval elapses
 * - The full fetch-to-write latency is under 30 seconds (plan.md Performance Goal)
 *
 * Uses in-process fakes for the data source and BLE transport so the test
 * runs without hardware or network.
 */
@RunWith(AndroidJUnit4::class)
class WeatherUpdateIntegrationTest {
    private lateinit var dataSource: ControllableWeatherDataSource
    private lateinit var recordingTransport: RecordingTransport

    private var now: Instant = Instant.parse("2026-06-01T00:00:00Z")

    @Before
    fun setup() {
        dataSource = ControllableWeatherDataSource()
        recordingTransport = RecordingTransport()
        now = Instant.parse("2026-06-01T00:00:00Z")
    }

    private fun createManager(): WeatherManager {
        return WeatherManager(
            dataSource = dataSource,
            transport = recordingTransport,
            intervalHoursProvider = { WeatherManager.DEFAULT_INTERVAL_HOURS },
            hasLocationPermission = { true },
            currentLocation = { LocationFix(35.68, 139.76) },
            clock = { now },
        )
    }

    @Test
    fun manualTriggerWritesSevenBytePayload() =
        runTest {
            val manager = createManager()
            dataSource.nextResult = Result.success(weatherData())

            val result = manager.updateWeather()

            assertTrue("Manual trigger must succeed", result.isSuccess)
            assertEquals("Exactly one payload must be written", 1, recordingTransport.payloads.size)

            val payload = recordingTransport.payloads[0]
            assertEquals("Weather payload must be 7 bytes", 7, payload.size)
            assertEquals("Head byte must be 0x31", 0x31, payload[0].toInt() and 0xFF)
        }

    @Test
    fun payloadIsWrittenAfterConfiguredIntervalElapses() =
        runTest {
            val manager = createManager()
            dataSource.nextResult = Result.success(weatherData())

            // First trigger
            manager.updateWeather()
            assertEquals(1, recordingTransport.payloads.size)

            // Interval has not elapsed: manager reports not due
            now = now.plus(Duration.ofHours(5))
            assertFalse("5h < 6h interval, not due", manager.isDue())

            // Interval elapses: manager reports due and the next trigger writes again
            now = Instant.parse("2026-06-01T06:00:00Z")
            assertTrue("6h interval elapsed, due", manager.isDue())

            val second = manager.updateWeather()
            assertTrue(second.isSuccess)
            assertEquals("Second payload after interval", 2, recordingTransport.payloads.size)
            assertEquals("Weather payload must be 7 bytes", 7, recordingTransport.payloads[1].size)
        }

    @Test
    fun fetchToWriteLatencyIsUnderThirtySeconds() =
        runTest {
            val manager = createManager()
            dataSource.nextResult = Result.success(weatherData())

            val start = Instant.now()
            val result = manager.updateWeather()
            val elapsed = Duration.between(start, Instant.now())

            assertTrue("Update must succeed", result.isSuccess)
            assertEquals(1, recordingTransport.payloads.size)

            val latencyMs = elapsed.toMillis()
            assertTrue(
                "fetch-to-write latency ${latencyMs}ms must be under 30000ms",
                latencyMs < 30_000,
            )
        }

    @Test
    fun stalePayloadIsRewrittenOnApiError() =
        runTest {
            val manager = createManager()

            dataSource.nextResult = Result.success(weatherData())
            manager.updateWeather()

            dataSource.nextResult = Result.failure(RuntimeException("API down"))
            val result = manager.updateWeather()

            assertTrue("Stale fallback must succeed", result.isSuccess)
            assertTrue(result.getOrNull()!!.stale)
            assertEquals("Original + stale write", 2, recordingTransport.payloads.size)
            assertEquals("Stale payload must be 7 bytes", 7, recordingTransport.payloads[1].size)
        }

    @Test
    fun writtenPayloadsAreSevenBytesAcrossConditions() =
        runTest {
            val manager = createManager()

            WeatherCondition.entries.take(5).forEach { condition ->
                dataSource.nextResult = Result.success(weatherData(condition = condition))
                val result = manager.updateWeather()
                assertTrue("Update for $condition must succeed", result.isSuccess)
            }

            assertEquals(WeatherCondition.entries.take(5).size, recordingTransport.payloads.size)
            recordingTransport.payloads.forEach { payload ->
                assertEquals("Every payload must be 7 bytes", 7, payload.size)
            }
        }

    private fun weatherData(condition: WeatherCondition = WeatherCondition.CLEAR) =
        WeatherData(
            temperature = 21,
            conditions = condition,
            timestamp = Instant.now(),
            location = "Tokyo",
            weatherCode = condition.toHexCode(),
        )

    /** In-process [WeatherManager.BleTransport] that records every payload. */
    private class RecordingTransport : WeatherManager.BleTransport {
        val payloads = mutableListOf<ByteArray>()

        override suspend fun writeData(payload: ByteArray) {
            payloads.add(payload.copyOf())
        }
    }

    /** In-process [WeatherDataSource] returning a configured result. */
    private class ControllableWeatherDataSource : WeatherDataSource {
        var nextResult: Result<WeatherData>? = null
        private var last: WeatherData? = null

        override suspend fun fetchWeather(
            latitude: Double?,
            longitude: Double?,
            city: String?,
        ): Result<WeatherData> {
            val result = nextResult ?: Result.failure(IllegalStateException("no result"))
            result.onSuccess { last = it }
            return result
        }

        override fun lastSuccessfulWeather(): WeatherData? = last
    }
}
