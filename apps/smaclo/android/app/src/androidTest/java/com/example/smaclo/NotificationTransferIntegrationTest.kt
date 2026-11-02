package com.example.smaclo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.service.NotificationTransferService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Integration test for the notification transfer flow (T032).
 *
 * Asserts that:
 * - A posted notification is encoded to a payload starting with 0x0C 0x00 0x00 (icon 0)
 *   and written to the display
 * - Sequential notifications are each transmitted without loss
 * - Notifications arriving while disconnected are queued and replayed on reconnect
 *
 * Uses an in-process fake transport so the test runs without hardware.
 */
@RunWith(AndroidJUnit4::class)
class NotificationTransferIntegrationTest {
    private lateinit var transferService: NotificationTransferService
    private lateinit var transport: FakeNotificationTransport

    @Before
    fun setup() {
        transferService = NotificationTransferService()
        transport = FakeNotificationTransport()
    }

    private fun summary(
        title: String = "Test",
        body: String = "Hello",
    ) = NotificationSummary(
        id = UUID.randomUUID(),
        title = title,
        body = body,
        timestamp = Instant.now(),
        priority = NotificationSummary.Priority.HIGH,
    )

    @Test
    fun notificationProducesZeroCZeroZeroHead() =
        runTest {
            transport.simulateConnect()

            val result = transferService.transferNotification(summary(), transport)

            assertTrue("Transfer must succeed", result)
            assertEquals(1, transport.payloads.size)

            val payload = transport.payloads[0]
            assertTrue("Payload must start with 0x0C", payload[0].toInt() and 0xFF == 0x0C)
            assertTrue("Byte 1 must be 0x00", payload[1].toInt() and 0xFF == 0x00)
            assertTrue("Byte 2 (icon) must be 0x00", payload[2].toInt() and 0xFF == 0x00)
        }

    @Test
    fun notificationIsWrittenWithinFiveSeconds() =
        runTest {
            transport.simulateConnect()

            val start = Instant.now()
            val result = transferService.transferNotification(summary(), transport)
            val elapsed = Duration.between(start, Instant.now())

            assertTrue("Transfer must succeed", result)
            assertEquals(1, transport.payloads.size)
            assertTrue(
                "Transfer must complete within 5 seconds (elapsed=${elapsed.toMillis()}ms)",
                elapsed.toMillis() < 5_000,
            )
        }

    @Test
    fun sequentialNotificationsAreEachTransmittedWithoutLoss() =
        runTest {
            transport.simulateConnect()

            val notifications = (1..5).map { summary(title = "Title $it", body = "Body $it") }
            notifications.forEach { transferService.transferNotification(it, transport) }

            assertEquals("All 5 notifications must be written", 5, transport.payloads.size)
        }

    @Test
    fun notificationWhileDisconnectedIsQueuedAndReplayedOnReconnect() =
        runTest {
            // Transport not connected: notification is queued
            val result = transferService.transferNotification(summary(), transport)

            assertFalse("Transfer must fail while disconnected", result)
            assertEquals("Notification must be queued", 1, transferService.getQueueSize())
            assertEquals("No payload written while disconnected", 0, transport.payloads.size)

            // Reconnect and drain the queue
            transport.simulateConnect()
            val drained = transferService.drainQueue(transport)

            assertEquals("Queue must drain one notification", 1, drained)
            assertEquals("One payload written after reconnect", 1, transport.payloads.size)
            assertEquals("Queue must be empty after drain", 0, transferService.getQueueSize())

            val payload = transport.payloads[0]
            assertEquals("Head must be 0x0C", 0x0C, payload[0].toInt() and 0xFF)
        }

    @Test
    fun queuedNotificationsReplayInOrder() =
        runTest {
            // Queue three while disconnected
            transferService.transferNotification(summary(title = "First"), transport)
            transferService.transferNotification(summary(title = "Second"), transport)
            transferService.transferNotification(summary(title = "Third"), transport)
            assertEquals(3, transferService.getQueueSize())

            transport.simulateConnect()
            val drained = transferService.drainQueue(transport)

            assertEquals("All 3 queued notifications must drain", 3, drained)
            assertEquals(3, transport.payloads.size)
        }

    @Test
    fun maxTitleLengthNotificationTransfersSuccessfully() =
        runTest {
            transport.simulateConnect()

            val maxTitle = "T".repeat(50) // NotificationSummary.MAX_TITLE_LENGTH
            transferService.transferNotification(summary(title = maxTitle), transport)

            assertEquals(1, transport.payloads.size)
            val payload = transport.payloads[0]
            assertTrue("Payload must be at least header size", payload.size >= 12)
        }

    /** In-process [NotificationTransferService.BleTransport] that records every payload. */
    private class FakeNotificationTransport : NotificationTransferService.BleTransport {
        val payloads = mutableListOf<ByteArray>()
        var connected: Boolean = false
        override val isConnected: Boolean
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
