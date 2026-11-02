package com.example.smaclo

import com.example.smaclo.data.WeatherCondition
import com.example.smaclo.data.WeatherData
import com.example.smaclo.fake.FakeBleTransport
import com.example.smaclo.fake.asWeatherTransport
import com.example.smaclo.weather.LocationFix
import com.example.smaclo.weather.WeatherApiException
import com.example.smaclo.weather.WeatherDataSource
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Unit tests for WeatherManager (T043).
 *
 * Tests:
 * - 6-hour default update interval
 * - API error re-sends the last successful payload with a stale flag
 * - Out-of-range temperature values are rejected before transmission
 * - Location permission verification (T052)
 */
class WeatherManagerTest {
    private lateinit var fakeTransport: FakeBleTransport
    private lateinit var dataSource: FakeWeatherDataSource

    /** Mutable clock for interval tests. */
    private var now: Instant = Instant.parse("2026-01-01T00:00:00Z")

    @Before
    fun setup() {
        fakeTransport = FakeBleTransport()
        fakeTransport.simulateConnect()
        dataSource = FakeWeatherDataSource()
        now = Instant.parse("2026-01-01T00:00:00Z")
    }

    private fun createManager(
        hasLocationPermission: () -> Boolean = { true },
        location: LocationFix? = LocationFix(35.68, 139.76),
    ): WeatherManager {
        return WeatherManager(
            dataSource = dataSource,
            transport = fakeTransport.asWeatherTransport(),
            intervalHoursProvider = { WeatherManager.DEFAULT_INTERVAL_HOURS },
            hasLocationPermission = hasLocationPermission,
            currentLocation = { location },
            clock = { now },
        )
    }

    private fun weatherData(
        temperature: Int = 21,
        condition: WeatherCondition = WeatherCondition.CLEAR,
    ) = WeatherData(
        temperature = temperature,
        conditions = condition,
        timestamp = Instant.now(),
        location = "Tokyo",
        weatherCode = condition.toHexCode(),
    )

    // ==================== 6-hour Default Interval ====================

    @Test
    fun `default update interval is 6 hours`() {
        val manager = createManager()

        assertEquals(6, WeatherManager.DEFAULT_INTERVAL_HOURS)
        assertEquals(6, manager.getDefaultIntervalHours())
    }

    @Test
    fun `isDue is true before the first fetch`() {
        val manager = createManager()

        assertTrue("No fetch yet, update should be due", manager.isDue())
    }

    @Test
    fun `isDue becomes true only after 6 hours`() =
        runTest {
            val manager = createManager()
            dataSource.nextResult = Result.success(weatherData())

            manager.updateWeather()
            assertFalse("Just fetched, not due", manager.isDue())

            // 5 hours 59 minutes later: still not due
            now = now.plus(Duration.ofMinutes(5 * 60 + 59))
            assertFalse("Before 6h interval, not due", manager.isDue())

            // 6 hours after the fetch: due again
            now = Instant.parse("2026-01-01T06:00:00Z")
            assertTrue("After 6h interval, due", manager.isDue())
        }

    // ==================== Stale Fallback on API Error ====================

    @Test
    fun `API error re-sends last successful payload with stale flag`() =
        runTest {
            val manager = createManager()

            // First fetch succeeds
            dataSource.nextResult = Result.success(weatherData(temperature = 21))
            val first = manager.updateWeather()

            assertTrue("First update should succeed", first.isSuccess)
            assertFalse("Fresh data is not stale", first.getOrNull()!!.stale)
            assertFalse("Manager not stale after fresh data", manager.isStale())

            // Second fetch fails (API error)
            dataSource.nextResult = Result.failure(WeatherApiException("HTTP 500"))
            val second = manager.updateWeather()

            assertTrue("Stale fallback should succeed", second.isSuccess)
            assertTrue("Result must be flagged stale", second.getOrNull()!!.stale)
            assertTrue("Manager must report stale", manager.isStale())

            // The cached payload was re-transmitted unchanged
            val weatherPayloads = fakeTransport.getWeatherPayloads()
            assertEquals("Original + stale payload = 2 writes", 2, weatherPayloads.size)
            assertArrayEquals(
                "Stale re-send must be identical to the cached payload",
                weatherPayloads[0],
                weatherPayloads[1],
            )
            assertEquals("Payload must be 7 bytes", 7, weatherPayloads[1].size)
        }

    @Test
    fun `API error with no cache fails and writes nothing`() =
        runTest {
            val manager = createManager()

            dataSource.nextResult = Result.failure(WeatherApiException("network down"))
            val result = manager.updateWeather()

            assertTrue("No cache, update must fail", result.isFailure)
            assertEquals("Nothing should be written", 0, fakeTransport.writtenPayloads.size)
            assertFalse("Manager not stale without cache", manager.isStale())
        }

    // ==================== Out-of-range Temperature Rejection ====================

    @Test
    fun `out-of-range temperature is rejected before transmission`() =
        runTest {
            val manager = createManager()

            // A data source that (incorrectly) produced an out-of-range temperature
            val invalid = mockk<WeatherData>()
            every { invalid.temperature } returns 100
            dataSource.nextResult = Result.success(invalid)

            val result = manager.updateWeather()

            assertTrue("Out-of-range temperature must be rejected", result.isFailure)
            assertEquals(
                "Nothing must be transmitted",
                0,
                fakeTransport.writtenPayloads.size,
            )
        }

    @Test
    fun `temperature below minimum is rejected before transmission`() =
        runTest {
            val manager = createManager()

            val invalid = mockk<WeatherData>()
            every { invalid.temperature } returns -51
            dataSource.nextResult = Result.success(invalid)

            val result = manager.updateWeather()

            assertTrue("Temperature below -50 must be rejected", result.isFailure)
            assertEquals(0, fakeTransport.writtenPayloads.size)
        }

    @Test
    fun `fetch failure caused by invalid temperature writes nothing when no cache exists`() =
        runTest {
            val manager = createManager()

            dataSource.nextResult =
                Result.failure(
                    WeatherApiException("Temperature 100°C outside valid range -50..60"),
                )

            val result = manager.updateWeather()

            assertTrue(result.isFailure)
            assertEquals(0, fakeTransport.writtenPayloads.size)
        }

    // ==================== Location Permission Verification (T052) ====================

    @Test
    fun `fetch is skipped when location permission is missing`() =
        runTest {
            val manager = createManager(hasLocationPermission = { false })
            dataSource.nextResult = Result.success(weatherData())

            val result = manager.updateWeather()

            assertTrue("Must fail without location permission", result.isFailure)
            assertTrue(
                "Failure must be a SecurityException",
                result.exceptionOrNull() is SecurityException,
            )
            assertEquals("No fetch must be attempted", 0, dataSource.fetchCount)
            assertEquals("Nothing must be transmitted", 0, fakeTransport.writtenPayloads.size)
        }

    @Test
    fun `fetch uses coordinates when location is available`() =
        runTest {
            val manager = createManager(location = LocationFix(35.68, 139.76))
            dataSource.nextResult = Result.success(weatherData())

            val result = manager.updateWeather()

            assertTrue(result.isSuccess)
            assertEquals(35.68, dataSource.lastLatitude!!, 0.0001)
            assertEquals(139.76, dataSource.lastLongitude!!, 0.0001)
            assertEquals(1, fakeTransport.getWeatherPayloads().size)
            assertEquals("Payload must be 7 bytes", 7, fakeTransport.lastWrittenPayload()!!.size)
        }

    @Test
    fun `successful transmission clears the stale flag`() =
        runTest {
            val manager = createManager()

            dataSource.nextResult = Result.success(weatherData())
            manager.updateWeather()

            dataSource.nextResult = Result.failure(WeatherApiException("down"))
            manager.updateWeather()
            assertTrue("Stale after API error", manager.isStale())

            dataSource.nextResult = Result.success(weatherData(temperature = 18))
            val result = manager.updateWeather()

            assertTrue(result.isSuccess)
            assertFalse("Fresh data clears stale flag", manager.isStale())
            assertFalse("Result not stale", result.getOrNull()!!.stale)
        }

    // ==================== Test Double ====================

    /**
     * Controllable [WeatherDataSource] test double.
     */
    private class FakeWeatherDataSource : WeatherDataSource {
        /** Result returned by the next fetch. */
        var nextResult: Result<WeatherData>? = null

        /** Number of fetch calls. */
        var fetchCount: Int = 0
            private set

        /** Coordinates of the last fetch. */
        var lastLatitude: Double? = null
            private set
        var lastLongitude: Double? = null
            private set

        private var lastSuccessful: WeatherData? = null

        override suspend fun fetchWeather(
            latitude: Double?,
            longitude: Double?,
            city: String?,
        ): Result<WeatherData> {
            fetchCount++
            lastLatitude = latitude
            lastLongitude = longitude

            val result = nextResult ?: Result.failure(WeatherApiException("no result configured"))
            result.onSuccess { lastSuccessful = it }
            return result
        }

        override fun lastSuccessfulWeather(): WeatherData? = lastSuccessful
    }
}
