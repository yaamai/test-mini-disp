package com.example.smaclo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class SmartphoneTest {
    private val testId = UUID.randomUUID()

    @Test
    fun `default Smartphone has correct BLE UUIDs`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")

        assertEquals(Smartphone.BLE_SERVICE_UUID, smartphone.bleServiceUuid)
        assertEquals(Smartphone.BLE_WRITE_CHARACTERISTIC_UUID, smartphone.bleWriteCharacteristicUuid)
    }

    @Test
    fun `BLE service UUID matches protocol contract`() {
        assertEquals("BF400001-DFE4-4CE7-AC84-75737BE65351", Smartphone.BLE_SERVICE_UUID)
    }

    @Test
    fun `BLE write characteristic UUID matches protocol contract`() {
        assertEquals("BF400002-DFE4-4CE7-AC84-75737BE65351", Smartphone.BLE_WRITE_CHARACTERISTIC_UUID)
    }

    @Test
    fun `default bleStatus is DISCONNECTED`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")

        assertEquals(BleStatus.DISCONNECTED, smartphone.bleStatus)
    }

    @Test
    fun `default lastSync is null`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")

        assertNull(smartphone.lastSync)
    }

    @Test
    fun `default model is null`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")

        assertNull(smartphone.model)
    }

    @Test
    fun `default permissions are all false`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")

        assertFalse(smartphone.permissions.location)
        assertFalse(smartphone.permissions.bluetooth)
        assertFalse(smartphone.permissions.notifications)
    }

    @Test
    fun `osVersion is preserved`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.2.1")

        assertEquals("14.2.1", smartphone.osVersion)
    }

    @Test
    fun `lastSync is preserved when set`() {
        val syncTime = Instant.parse("2024-12-31T23:59:59Z")
        val smartphone = Smartphone(id = testId, osVersion = "14.0", lastSync = syncTime)

        assertNotNull(smartphone.lastSync)
        assertEquals(syncTime, smartphone.lastSync)
    }

    @Test
    fun `model is preserved when set`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0", model = "Pixel 8")

        assertEquals("Pixel 8", smartphone.model)
    }

    @Test
    fun `data class copy preserves identity`() {
        val smartphone = Smartphone(id = testId, osVersion = "14.0")
        val copy = smartphone.copy(bleStatus = BleStatus.CONNECTED)

        assertEquals(smartphone.id, copy.id)
        assertEquals(BleStatus.CONNECTED, copy.bleStatus)
    }

    @Test
    fun `BLE_STATUS enum values are complete`() {
        val values = BleStatus.values().map { it.name }.toSet()

        assertTrue(values.contains("DISCONNECTED"))
        assertTrue(values.contains("CONNECTING"))
        assertTrue(values.contains("CONNECTED"))
        assertTrue(values.contains("ERROR"))
    }

    // ==================== PermissionState Tests ====================

    @Test
    fun `PermissionState allGranted is false by default`() {
        assertFalse(PermissionState().allGranted)
    }

    @Test
    fun `PermissionState allGranted is true when all granted`() {
        val state = PermissionState(location = true, bluetooth = true, notifications = true)

        assertTrue(state.allGranted)
    }

    @Test
    fun `PermissionState allGranted is false when only two granted`() {
        assertFalse(PermissionState(location = true, bluetooth = true, notifications = false).allGranted)
        assertFalse(PermissionState(location = true, bluetooth = false, notifications = true).allGranted)
        assertFalse(PermissionState(location = false, bluetooth = true, notifications = true).allGranted)
    }
}
