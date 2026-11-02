package com.example.smaclo.connection

import com.example.smaclo.data.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RED tests for the manual-disconnect policy (003 FR-011).
 */
class AutoConnectPolicyTest {
    @Test
    fun `auto connect allowed when not suspended`() {
        assertEquals(AutoConnectPolicy.Decision.CONNECT, AutoConnectPolicy.decide(suspended = false))
    }

    @Test
    fun `auto connect skipped while suspended`() {
        assertEquals(AutoConnectPolicy.Decision.SKIP, AutoConnectPolicy.decide(suspended = true))
    }

    @Test
    fun `disconnect action available while connected or connecting`() {
        assertTrue(AutoConnectPolicy.disconnectActionAvailable(ConnectionStatus.CONNECTED))
        assertTrue(AutoConnectPolicy.disconnectActionAvailable(ConnectionStatus.RECONNECTING))
    }

    @Test
    fun `disconnect action unavailable while disconnected`() {
        assertFalse(AutoConnectPolicy.disconnectActionAvailable(ConnectionStatus.DISCONNECTED))
    }
}
