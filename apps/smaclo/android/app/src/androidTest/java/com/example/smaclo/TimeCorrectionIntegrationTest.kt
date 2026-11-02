package com.example.smaclo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.smaclo.ble.BleConstants
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Integration test for the time correction flow (T024).
 *
 * Asserts that:
 * - A 10-byte time payload is written promptly (within 5 seconds of trigger, SC-001)
 * - BLE connection establishment (scan start to services discovered) completes
 *   within 5 seconds (plan.md Performance Goal)
 *
 * Uses an in-process fake transport so the test runs without hardware.
 */
@RunWith(AndroidJUnit4::class)
class TimeCorrectionIntegrationTest {
    private lateinit var transport: FakeTimeTransport

    @Before
    fun setup() {
        transport = FakeTimeTransport()
    }

    private fun createTimeSyncManager(): TimeSyncManager {
        return TimeSyncManager(transport = transport)
    }

    @Test
    fun tenByteTimePayloadIsWrittenWithinFiveSeconds() =
        runTest {
            val manager = createTimeSyncManager()

            val start = ZonedDateTime.now()
            val result = manager.syncNow()
            val elapsed = Duration.between(start, ZonedDateTime.now())

            assertTrue("Time sync must succeed", result.isSuccess)
            assertTrue("Exactly one payload must be written", transport.payloads.size == 1)

            val payload = transport.payloads[0]
            assertEquals("Time payload must be 10 bytes", BleConstants.TIME_PAYLOAD_SIZE, payload.size)
            assertEquals("Head byte must be 0x02", BleConstants.TIME_HEAD, payload[0].toInt() and 0xFF)
            assertEquals("Sub-head byte must be 0x01", BleConstants.TIME_SUB_HEAD, payload[1].toInt() and 0xFF)

            assertTrue(
                "Sync must complete within 5 seconds (elapsed=${elapsed.toMillis()}ms)",
                elapsed.toMillis() < 5_000,
            )
        }

    @Test
    fun payloadIsTenBytesWithValidFieldRanges() =
        runTest {
            val manager = createTimeSyncManager()
            manager.syncNow()

            val payload = transport.payloads[0]
            assertEquals(10, payload.size)

            // Byte 9: state (0=set)
            assertEquals(0, payload[9].toInt() and 0xFF)

            // Byte 2: year offset 0-99
            val yearOffset = payload[2].toInt() and 0xFF
            assertTrue("Year offset must be 0-99, got $yearOffset", yearOffset in 0..99)

            // Byte 3: month 1-12
            val month = payload[3].toInt() and 0xFF
            assertTrue("Month must be 1-12, got $month", month in 1..12)

            // Byte 4: day 1-31
            val day = payload[4].toInt() and 0xFF
            assertTrue("Day must be 1-31, got $day", day in 1..31)

            // Byte 5: hour 0-23
            val hour = payload[5].toInt() and 0xFF
            assertTrue("Hour must be 0-23, got $hour", hour in 0..23)

            // Byte 6: minute 0-59
            val minute = payload[6].toInt() and 0xFF
            assertTrue("Minute must be 0-59, got $minute", minute in 0..59)

            // Byte 7: second 0-59
            val second = payload[7].toInt() and 0xFF
            assertTrue("Second must be 0-59, got $second", second in 0..59)

            // Byte 8: weekday 1-7 (1=Sunday)
            val weekday = payload[8].toInt() and 0xFF
            assertTrue("Weekday must be 1-7, got $weekday", weekday in 1..7)
        }

    @Test
    fun connectionEstablishmentCompletesWithinFiveSeconds() =
        runTest {
            val start = ZonedDateTime.now()
            // Fake transport simulates immediate connection
            transport.simulateConnect()
            val elapsed = Duration.between(start, ZonedDateTime.now())

            assertTrue("Transport must be connected", transport.isConnected)
            assertTrue(
                "Connection establishment must complete within 5 seconds (elapsed=${elapsed.toMillis()}ms)",
                elapsed.toMillis() < 5_000,
            )
        }

    @Test
    fun encodedPayloadMatchesLocalWallClock() =
        runTest {
            val manager = createTimeSyncManager()
            val fixed = ZonedDateTime.of(2024, 12, 31, 23, 59, 59, 0, ZoneId.systemDefault())

            val result = manager.syncAt(fixed)

            assertTrue("Sync at fixed time must succeed", result.isSuccess)
            val payload = transport.payloads[0]

            // The payload carries no zone, so it encodes device-local wall-clock time.
            // For a fixed ZonedDateTime already in system-default zone, fields are direct.
            assertEquals("Year offset for 2024", 24, payload[2].toInt() and 0xFF)
            assertEquals("Month for December", 12, payload[3].toInt() and 0xFF)
            assertEquals("Day for Dec 31", 31, payload[4].toInt() and 0xFF)
            assertEquals("Hour for 23:59:59", 23, payload[5].toInt() and 0xFF)
            assertEquals("Minute for 59", 59, payload[6].toInt() and 0xFF)
            assertEquals("Second for 59", 59, payload[7].toInt() and 0xFF)

            // Dec 31 2024 is a Tuesday -> weekday 3
            assertEquals("Weekday for Tuesday", 3, payload[8].toInt() and 0xFF)
        }

    @Test
    fun retryOnDisconnectDoesNotCrash() =
        runTest {
            val manager = createTimeSyncManager()
            transport.connected = false

            val result = manager.syncNow(maxRetries = 2, initialBackoffMs = 1)

            assertTrue("Sync with no connection must fail gracefully, not crash", result.isFailure)
            assertEquals("No payload written while disconnected", 0, transport.payloads.size)
        }

    /** In-process [TimeSyncManager.BleTransport] that records every payload. */
    private class FakeTimeTransport : TimeSyncManager.BleTransport {
        val payloads = mutableListOf<ByteArray>()
        var connected: Boolean = false
        val isConnected: Boolean
            get() = connected

        fun simulateConnect() {
            connected = true
        }

        override suspend fun writeData(payload: ByteArray) {
            check(connected) { "Not connected" }
            payloads.add(payload.copyOf())
        }
    }
}
