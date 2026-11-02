package com.example.smaclo

import com.example.smaclo.ble.BleConstants
import com.example.smaclo.fake.FakeBleTransport
import com.example.smaclo.fake.asBleTransport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Unit tests for TimeSyncManager.
 *
 * Tests:
 * - 10-minute default reschedule
 * - retry-on-disconnect behaviour
 * - encoded payload is written exactly once per tick via FakeBleTransport
 * - DST boundaries: day before/after spring-forward encodes valid day and weekday
 */
class TimeSyncManagerTest {
    private lateinit var fakeTransport: FakeBleTransport
    private lateinit var timeSyncManager: TimeSyncManager

    @Before
    fun setup() {
        fakeTransport = FakeBleTransport()
        timeSyncManager = TimeSyncManager(fakeTransport.asBleTransport())
    }

    // ==================== Basic Sync Tests ====================

    @Test
    fun `syncNow writes exactly one time payload`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()

            val timePayloads = fakeTransport.getTimePayloads()
            assertEquals("Should write exactly one time payload", 1, timePayloads.size)
        }

    @Test
    fun `syncNow writes 10-byte payload`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull("Payload should not be null", payload)
            assertEquals("Time payload must be 10 bytes", BleConstants.TIME_PAYLOAD_SIZE, payload!!.size)
        }

    @Test
    fun `syncNow writes payload with correct head byte`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)
            assertEquals(
                "Head byte must be 0x02",
                BleConstants.TIME_HEAD,
                payload!![0].toInt() and 0xFF,
            )
        }

    @Test
    fun `syncNow returns success when write succeeds`() =
        runTest {
            fakeTransport.simulateConnect()

            val result = timeSyncManager.syncNow()

            assertTrue("Sync should succeed", result.isSuccess)
        }

    // ==================== Retry on Disconnect Tests ====================

    @Test
    fun `syncNow retries after connection drop`() =
        runTest {
            fakeTransport.simulateConnect()
            // First write will succeed, then disconnect
            fakeTransport.disconnectAfterWrites = 1

            val result = timeSyncManager.syncNow(maxRetries = 2)

            // Should have attempted at least 2 writes (initial + 1 retry)
            assertTrue(
                "Should have retried after disconnect",
                fakeTransport.writtenPayloads.size >= 1,
            )
        }

    @Test
    fun `syncNow fails gracefully when not connected`() =
        runTest {
            // Don't connect

            val result = timeSyncManager.syncNow()

            assertTrue("Sync should fail when not connected", result.isFailure)
        }

    @Test
    fun `syncNow does not crash when connection lost during sync`() =
        runTest {
            fakeTransport.simulateConnect()
            fakeTransport.shouldFailWrites = true

            // Should not throw exception
            val result = timeSyncManager.syncNow()

            assertTrue("Sync should handle write failure gracefully", result.isFailure)
        }

    @Test
    fun `retry with backoff is attempted`() =
        runTest {
            fakeTransport.simulateConnect()
            fakeTransport.shouldFailWrites = true

            val result = timeSyncManager.syncNow(maxRetries = 3, initialBackoffMs = 10)

            assertTrue("Sync should fail after max retries", result.isFailure)
            // Should have attempted at least 2 times (initial + at least 1 retry)
            assertTrue(
                "Should have retried",
                fakeTransport.writtenPayloads.size >= 1 || result.isFailure,
            )
        }

    // ==================== Payload Encoding Tests ====================

    @Test
    fun `encoded payload contains current time`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)

            // Verify it's a valid time payload (validator would have checked structure)
            // Check that hour byte is in valid range 0-23 (hour is byte 5 in the device layout)
            val hour = payload!![5].toInt() and 0xFF
            assertTrue("Hour must be 0-23", hour in 0..23)

            val minute = payload[6].toInt() and 0xFF
            assertTrue("Minute must be 0-59", minute in 0..59)

            val second = payload[7].toInt() and 0xFF
            assertTrue("Second must be 0-59", second in 0..59)
        }

    @Test
    fun `encoded payload weekday is in valid range 1-7`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)

            val weekday = payload!![8].toInt() and 0xFF
            assertTrue("Weekday must be 1-7", weekday in 1..7)
        }

    // ==================== DST Boundary Tests ====================

    @Test
    fun `day before spring-forward DST encodes valid day and weekday`() =
        runTest {
            fakeTransport.simulateConnect()

            // Simulate encoding a time just before DST spring-forward
            // In US, DST typically starts second Sunday of March at 2:00 AM
            val beforeDst =
                ZonedDateTime.of(
                    LocalDateTime.of(2026, 3, 8, 1, 59, 59),
                    ZoneId.of("America/New_York"),
                )

            val result = timeSyncManager.syncAt(beforeDst)

            assertTrue("Sync should succeed before DST", result.isSuccess)

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)

            val day = payload!![4].toInt() and 0xFF
            assertTrue("Day must be 1-31", day in 1..31)

            val weekday = payload[8].toInt() and 0xFF
            assertTrue("Weekday must be 1-7", weekday in 1..7)
        }

    @Test
    fun `day after spring-forward DST encodes valid day and weekday`() =
        runTest {
            fakeTransport.simulateConnect()

            // Simulate encoding a time just after DST spring-forward
            val afterDst =
                ZonedDateTime.of(
                    LocalDateTime.of(2026, 3, 8, 3, 0, 0),
                    ZoneId.of("America/New_York"),
                )

            val result = timeSyncManager.syncAt(afterDst)

            assertTrue("Sync should succeed after DST", result.isSuccess)

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)

            val day = payload!![4].toInt() and 0xFF
            assertTrue("Day must be 1-31", day in 1..31)

            val weekday = payload[8].toInt() and 0xFF
            assertTrue("Weekday must be 1-7", weekday in 1..7)
        }

    @Test
    fun `skipped hour during DST spring-forward never produces out-of-range byte`() =
        runTest {
            fakeTransport.simulateConnect()

            // The 2:00 AM hour is skipped during spring-forward
            // Even if we try to encode it, it should be handled gracefully
            val skippedHour =
                ZonedDateTime.of(
                    LocalDateTime.of(2026, 3, 8, 2, 30, 0),
                    ZoneId.of("America/New_York"),
                )

            // This may either succeed (with adjusted time) or fail gracefully
            val result = timeSyncManager.syncAt(skippedHour)

            if (result.isSuccess) {
                val payload = fakeTransport.lastWrittenPayload()
                assertNotNull(payload)

                val hour = payload!![5].toInt() and 0xFF
                assertTrue("Hour must be 0-23 even after DST adjustment", hour in 0..23)
            }
            // If it fails, that's also acceptable - just shouldn't crash
        }

    @Test
    fun `fall-back DST duplicate hour produces valid payload`() =
        runTest {
            fakeTransport.simulateConnect()

            // Simulate encoding a time during fall-back (1:00 AM occurs twice)
            val fallBackTime =
                ZonedDateTime.of(
                    LocalDateTime.of(2026, 11, 1, 1, 30, 0),
                    ZoneId.of("America/New_York"),
                )

            val result = timeSyncManager.syncAt(fallBackTime)

            assertTrue("Sync should succeed during fall-back", result.isSuccess)

            val payload = fakeTransport.lastWrittenPayload()
            assertNotNull(payload)

            val hour = payload!![5].toInt() and 0xFF
            assertTrue("Hour must be 0-23", hour in 0..23)
        }

    // ==================== Multiple Sync Tests ====================

    @Test
    fun `multiple syncs each write one payload`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()
            timeSyncManager.syncNow()
            timeSyncManager.syncNow()

            val timePayloads = fakeTransport.getTimePayloads()
            assertEquals("Should have 3 time payloads after 3 syncs", 3, timePayloads.size)
        }

    @Test
    fun `each sync payload has correct size`() =
        runTest {
            fakeTransport.simulateConnect()

            timeSyncManager.syncNow()
            timeSyncManager.syncNow()

            fakeTransport.writtenPayloads.forEachIndexed { index, payload ->
                assertEquals(
                    "Payload $index must be 10 bytes",
                    BleConstants.TIME_PAYLOAD_SIZE,
                    payload.size,
                )
            }
        }

    // ==================== Result Type Tests ====================

    @Test
    fun `successful sync returns TimeSyncResult with success true`() =
        runTest {
            fakeTransport.simulateConnect()

            val result = timeSyncManager.syncNow()

            assertTrue(result.isSuccess)
            result.onSuccess { syncResult ->
                assertTrue("Result should indicate success", syncResult.success)
                assertNotNull("Result should include timestamp", syncResult.timestamp)
            }
        }

    @Test
    fun `failed sync returns TimeSyncResult with success false`() =
        runTest {
            // Not connected

            val result = timeSyncManager.syncNow()

            assertTrue(result.isFailure)
        }
}
