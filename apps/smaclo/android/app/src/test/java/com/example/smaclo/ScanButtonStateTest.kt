package com.example.smaclo

import com.example.smaclo.data.ConnectionStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test for the "Select Display" scan button enablement rule.
 *
 * Regression for field bug: while already connected to a display the button
 * became pressable again because scan-finish re-enabled it unconditionally.
 *
 * Rule: the button is enabled only when DISCONNECTED and no scan is running.
 */
class ScanButtonStateTest {
    @Test
    fun `enabled when disconnected and not scanning`() {
        assertTrue(ScanButtonState.isEnabled(ConnectionStatus.DISCONNECTED, scanning = false))
    }

    @Test
    fun `disabled while connected`() {
        assertFalse(ScanButtonState.isEnabled(ConnectionStatus.CONNECTED, scanning = false))
    }

    @Test
    fun `disabled while reconnecting`() {
        assertFalse(ScanButtonState.isEnabled(ConnectionStatus.RECONNECTING, scanning = false))
    }

    @Test
    fun `disabled while scanning even when disconnected`() {
        assertFalse(ScanButtonState.isEnabled(ConnectionStatus.DISCONNECTED, scanning = true))
    }

    @Test
    fun `stays disabled when a scan finishes while connected`() {
        assertFalse(ScanButtonState.isEnabled(ConnectionStatus.CONNECTED, scanning = false))
        assertFalse(ScanButtonState.isEnabled(ConnectionStatus.RECONNECTING, scanning = false))
    }
}
