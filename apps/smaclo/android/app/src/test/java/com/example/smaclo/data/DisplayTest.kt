package com.example.smaclo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class DisplayTest {
    private val testId = UUID.randomUUID()

    @Test
    fun `default Display has null optional fields`() {
        val display = Display(id = testId)

        assertNull(display.lastReceivedTime)
        assertNull(display.lastNotification)
        assertNull(display.lastWeather)
    }

    @Test
    fun `default connectionStatus is DISCONNECTED`() {
        val display = Display(id = testId)

        assertEquals(ConnectionStatus.DISCONNECTED, display.connectionStatus)
    }

    @Test
    fun `lastReceivedTime is preserved when set`() {
        val time = Instant.parse("2024-12-31T23:59:59Z")
        val display = Display(id = testId, lastReceivedTime = time)

        assertNotNull(display.lastReceivedTime)
        assertEquals(time, display.lastReceivedTime)
    }

    @Test
    fun `lastNotification is preserved when set`() {
        val display = Display(id = testId, lastNotification = "Test message")

        assertEquals("Test message", display.lastNotification)
    }

    @Test
    fun `lastWeather is preserved when set`() {
        val display = Display(id = testId, lastWeather = "clear 21C")

        assertEquals("clear 21C", display.lastWeather)
    }

    @Test
    fun `data class copy preserves identity`() {
        val display = Display(id = testId)
        val copy = display.copy(connectionStatus = ConnectionStatus.CONNECTED)

        assertEquals(display.id, copy.id)
        assertEquals(ConnectionStatus.CONNECTED, copy.connectionStatus)
    }

    // ==================== ConnectionStatus State Machine Tests ====================

    @Test
    fun `ConnectionStatus enum values are complete`() {
        val values = ConnectionStatus.values().map { it.name }.toSet()

        assertTrue(values.contains("DISCONNECTED"))
        assertTrue(values.contains("CONNECTED"))
        assertTrue(values.contains("RECONNECTING"))
    }

    @Test
    fun `isConnected is true only for CONNECTED`() {
        assertTrue(ConnectionStatus.CONNECTED.isConnected)
        assertFalse(ConnectionStatus.DISCONNECTED.isConnected)
        assertFalse(ConnectionStatus.RECONNECTING.isConnected)
    }

    @Test
    fun `DISCONNECTED can only transition to CONNECTED`() {
        val next = ConnectionStatus.DISCONNECTED.nextStates

        assertEquals(listOf(ConnectionStatus.CONNECTED), next)
    }

    @Test
    fun `CONNECTED can transition to DISCONNECTED or RECONNECTING`() {
        val next = ConnectionStatus.CONNECTED.nextStates.toSet()

        assertEquals(setOf(ConnectionStatus.DISCONNECTED, ConnectionStatus.RECONNECTING), next)
    }

    @Test
    fun `RECONNECTING can transition to CONNECTED or DISCONNECTED`() {
        val next = ConnectionStatus.RECONNECTING.nextStates.toSet()

        assertEquals(setOf(ConnectionStatus.CONNECTED, ConnectionStatus.DISCONNECTED), next)
    }

    @Test
    fun `DISCONNECTED cannot transition to RECONNECTING`() {
        assertFalse(ConnectionStatus.DISCONNECTED.canTransitionTo(ConnectionStatus.RECONNECTING))
    }

    @Test
    fun `CONNECTED cannot transition to CONNECTED`() {
        assertFalse(ConnectionStatus.CONNECTED.canTransitionTo(ConnectionStatus.CONNECTED))
    }

    @Test
    fun `full disconnect-reconnect cycle is valid`() {
        // disconnected -> connected -> reconnecting -> connected
        assertTrue(ConnectionStatus.DISCONNECTED.canTransitionTo(ConnectionStatus.CONNECTED))
        assertTrue(ConnectionStatus.CONNECTED.canTransitionTo(ConnectionStatus.RECONNECTING))
        assertTrue(ConnectionStatus.RECONNECTING.canTransitionTo(ConnectionStatus.CONNECTED))
    }

    @Test
    fun `reconnecting failure path to disconnected is valid`() {
        assertTrue(ConnectionStatus.RECONNECTING.canTransitionTo(ConnectionStatus.DISCONNECTED))
    }
}
