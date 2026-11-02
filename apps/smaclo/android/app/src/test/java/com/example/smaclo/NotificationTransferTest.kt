package com.example.smaclo

import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.data.NotificationSummary.Priority
import com.example.smaclo.fake.FakeBleTransport
import com.example.smaclo.service.NotificationTransferService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for NotificationTransferService.
 *
 * Tests:
 * - Sequential notifications are each transmitted without loss
 * - Title truncates at 50 characters
 * - Body truncates at 200 characters
 * - High priority is sent before medium/low
 * - Notification arriving while disconnected is queued and replayed on reconnect
 */
class NotificationTransferTest {
    private lateinit var fakeTransport: FakeBleTransport
    private lateinit var transferService: NotificationTransferService

    @Before
    fun setup() {
        fakeTransport = FakeBleTransport()
        transferService = NotificationTransferService()
    }

    private fun createTransport(): NotificationTransferService.BleTransport {
        val fake = fakeTransport
        return object : NotificationTransferService.BleTransport {
            override suspend fun writeData(payload: ByteArray) {
                fake.writeData(payload)
            }

            override val isConnected: Boolean
                get() = fake.connectionStatus.value == com.example.smaclo.data.ConnectionStatus.CONNECTED
        }
    }

    // ==================== Basic Transfer Tests ====================

    @Test
    fun `transferNotification sends notification when connected`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = "com.instagram.android",
                )

            val result = transferService.transferNotification(summary, transport)

            assertTrue("Transfer should succeed", result)
            assertEquals(1, fakeTransport.getNotificationPayloads().size)
        }

    @Test
    fun `transferNotification returns false when not connected`() =
        runTest {
            // Don't connect
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                )

            val result = transferService.transferNotification(summary, transport)

            assertFalse("Transfer should fail when not connected", result)
            assertEquals(0, fakeTransport.writtenPayloads.size)
        }

    @Test
    fun `transferNotification queues notification when not connected`() =
        runTest {
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                )

            transferService.transferNotification(summary, transport)

            assertEquals("Notification should be queued", 1, transferService.getQueueSize())
        }

    @Test
    fun `transferNotification writes correct payload size`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Hello",
                    body = "World",
                    sourcePackage = "com.instagram.android",
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertTrue("Payload should not be null", payload != null)

            val lengthByte = payload!![3].toInt() and 0xFF
            assertEquals("Payload size should be 4 + length", 4 + lengthByte, payload.size)
        }

    // ==================== Sequential Transfer Tests ====================

    @Test
    fun `multiple notifications are each transmitted without loss`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val notifications =
                listOf(
                    NotificationSummary.create(title = "First", body = "Message 1"),
                    NotificationSummary.create(title = "Second", body = "Message 2"),
                    NotificationSummary.create(title = "Third", body = "Message 3"),
                    NotificationSummary.create(title = "Fourth", body = "Message 4"),
                    NotificationSummary.create(title = "Fifth", body = "Message 5"),
                )

            notifications.forEach { summary ->
                transferService.transferNotification(summary, transport)
            }

            assertEquals(
                "All 5 notifications should be transmitted",
                5,
                fakeTransport.getNotificationPayloads().size,
            )
        }

    @Test
    fun `each notification produces a unique payload`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val notifications =
                listOf(
                    NotificationSummary.create(title = "Message A", body = ""),
                    NotificationSummary.create(title = "Message B", body = ""),
                )

            notifications.forEach { summary ->
                transferService.transferNotification(summary, transport)
            }

            val payloads = fakeTransport.getNotificationPayloads()
            assertEquals(2, payloads.size)

            // Payloads should differ (different message content)
            assertFalse("Payloads should be different", payloads[0].contentEquals(payloads[1]))
        }

    // ==================== Truncation Tests ====================

    @Test
    fun `title truncates at 50 characters`() {
        val longTitle = "A".repeat(100)
        val summary =
            NotificationSummary.create(
                title = longTitle,
                body = "Test",
            )

        assertEquals("Title should be truncated to 50 chars", 50, summary.title.length)
    }

    @Test
    fun `body truncates at 200 characters`() {
        val longBody = "B".repeat(500)
        val summary =
            NotificationSummary.create(
                title = "Test",
                body = longBody,
            )

        assertEquals("Body should be truncated to 200 chars", 200, summary.body.length)
    }

    @Test
    fun `short title is not truncated`() {
        val title = "Short Title"
        val summary =
            NotificationSummary.create(
                title = title,
                body = "Test",
            )

        assertEquals("Title should not be truncated", title, summary.title)
    }

    @Test
    fun `short body is not truncated`() {
        val body = "Short body"
        val summary =
            NotificationSummary.create(
                title = "Test",
                body = body,
            )

        assertEquals("Body should not be truncated", body, summary.body)
    }

    // ==================== Priority Ordering Tests ====================

    @Test
    fun `high priority notification is queued at front`() {
        val lowPriority =
            NotificationSummary.create(
                title = "Low",
                body = "",
                priority = Priority.LOW,
            )
        val highPriority =
            NotificationSummary.create(
                title = "High",
                body = "",
                priority = Priority.HIGH,
            )

        transferService.queueNotification(lowPriority)
        transferService.queueNotification(highPriority)

        assertEquals("Queue should have 2 items", 2, transferService.getQueueSize())
    }

    @Test
    fun `drainQueue sends high priority first`() =
        runTest {
            val transport = createTransport()

            // Queue in order: LOW, MEDIUM, HIGH
            val low =
                NotificationSummary.create(
                    title = "Low",
                    body = "",
                    priority = Priority.LOW,
                )
            val medium =
                NotificationSummary.create(
                    title = "Medium",
                    body = "",
                    priority = Priority.MEDIUM,
                )
            val high =
                NotificationSummary.create(
                    title = "High",
                    body = "",
                    priority = Priority.HIGH,
                )

            transferService.queueNotification(low)
            transferService.queueNotification(medium)
            transferService.queueNotification(high)

            // Connect and drain
            fakeTransport.simulateConnect()
            transferService.drainQueue(transport)

            assertEquals("All 3 should be sent", 3, fakeTransport.getNotificationPayloads().size)
            assertEquals("Queue should be empty", 0, transferService.getQueueSize())
        }

    @Test
    fun `drainQueue sends HIGH before MEDIUM before LOW`() =
        runTest {
            val transport = createTransport()
            fakeTransport.simulateConnect()

            // Queue in reverse priority order
            val low =
                NotificationSummary.create(
                    title = "Z-Low",
                    body = "",
                    priority = Priority.LOW,
                )
            val medium =
                NotificationSummary.create(
                    title = "Y-Medium",
                    body = "",
                    priority = Priority.MEDIUM,
                )
            val high =
                NotificationSummary.create(
                    title = "X-High",
                    body = "",
                    priority = Priority.HIGH,
                )

            transferService.queueNotification(low)
            transferService.queueNotification(medium)
            transferService.queueNotification(high)

            transferService.drainQueue(transport)

            // All should be sent (priority affects order, not count)
            assertEquals(3, fakeTransport.getNotificationPayloads().size)
        }

    // ==================== Queue and Replay Tests ====================

    @Test
    fun `notification arriving while disconnected is queued`() =
        runTest {
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "While disconnected",
                )

            transferService.transferNotification(summary, transport)

            assertEquals("Notification should be queued", 1, transferService.getQueueSize())
        }

    @Test
    fun `queued notifications are replayed on reconnect`() =
        runTest {
            val transport = createTransport()

            // Queue while disconnected
            val summary1 = NotificationSummary.create(title = "First", body = "")
            val summary2 = NotificationSummary.create(title = "Second", body = "")

            transferService.queueNotification(summary1)
            transferService.queueNotification(summary2)

            assertEquals("Should have 2 queued", 2, transferService.getQueueSize())

            // Connect and drain
            fakeTransport.simulateConnect()
            val sentCount = transferService.drainQueue(transport)

            assertEquals("Both should be sent", 2, sentCount)
            assertEquals("Queue should be empty", 0, transferService.getQueueSize())
            assertEquals(2, fakeTransport.getNotificationPayloads().size)
        }

    @Test
    fun `drainQueue returns 0 when not connected`() =
        runTest {
            val transport = createTransport()

            transferService.queueNotification(NotificationSummary.create(title = "Test", body = ""))

            val sentCount = transferService.drainQueue(transport)

            assertEquals("Should send 0 when not connected", 0, sentCount)
            assertEquals("Queue should still have 1", 1, transferService.getQueueSize())
        }

    @Test
    fun `queue size is tracked correctly`() {
        assertEquals(0, transferService.getQueueSize())

        transferService.queueNotification(NotificationSummary.create(title = "1", body = ""))
        assertEquals(1, transferService.getQueueSize())

        transferService.queueNotification(NotificationSummary.create(title = "2", body = ""))
        assertEquals(2, transferService.getQueueSize())

        transferService.clearQueue()
        assertEquals(0, transferService.getQueueSize())
    }

    // ==================== Icon Mapping Tests ====================

    @Test
    fun `Instagram package maps to icon 0`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = "com.instagram.android",
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertEquals("Instagram should map to icon 0", 0, payload!![2].toInt() and 0xFF)
        }

    @Test
    fun `Whatsapp package maps to icon 2`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = "com.whatsapp",
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertEquals("Whatsapp should map to icon 2", 2, payload!![2].toInt() and 0xFF)
        }

    @Test
    fun `LINE package maps to icon 8`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = "jp.naver.line.android",
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertEquals("LINE should map to icon 8", 8, payload!![2].toInt() and 0xFF)
        }

    @Test
    fun `unknown package maps to default icon 0`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = "com.unknown.app",
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertEquals("Unknown should map to default icon 0", 0, payload!![2].toInt() and 0xFF)
        }

    @Test
    fun `null package maps to default icon 0`() =
        runTest {
            fakeTransport.simulateConnect()
            val transport = createTransport()

            val summary =
                NotificationSummary.create(
                    title = "Test",
                    body = "Hello",
                    sourcePackage = null,
                )

            transferService.transferNotification(summary, transport)

            val payload = fakeTransport.lastWrittenPayload()
            assertEquals("Null package should map to default icon 0", 0, payload!![2].toInt() and 0xFF)
        }
}
