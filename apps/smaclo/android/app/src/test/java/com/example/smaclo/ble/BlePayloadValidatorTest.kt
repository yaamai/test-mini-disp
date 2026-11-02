package com.example.smaclo.ble

import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Contract tests for BlePayloadValidator.
 *
 * Tests that the validator correctly enforces the display's fixed protocol:
 * - Time payload: exactly 10 bytes, byte 0 = 0x02
 * - Weather payload: exactly 7 bytes, bytes 0-3 = 31 01 01 01
 * - Notification payload: >= 12 bytes, starts with 0c 00 00
 */
class BlePayloadValidatorTest {
    // ==================== Time Payload Tests ====================

    @Test
    fun `valid time payload passes validation`() {
        // Dec 31, 2024 23:59:59, Tuesday (fields start at byte 2, state at byte 9)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x00,
            )
        BlePayloadValidator.validateTimePayload(payload) // Should not throw
    }

    @Test
    fun `valid time query payload passes validation`() {
        // Query time (state byte 9 = 0x01)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x01,
            )
        BlePayloadValidator.validateTimePayload(payload) // Should not throw
    }

    @Test
    fun `time payload with wrong size is rejected`() {
        // 9 bytes instead of 10
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03,
            )
        assertThrows(BleProtocolException.InvalidPayloadSize::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    @Test
    fun `time payload with wrong head byte is rejected`() {
        // Byte 0 = 0x31 (weather head) instead of 0x02
        val payload =
            byteArrayOf(
                0x31, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x00,
            )
        assertThrows(BleProtocolException.InvalidHeader::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    @Test
    fun `time payload with invalid month is rejected`() {
        // Month = 13 (byte 3, invalid)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0D, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x00,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    @Test
    fun `time payload with invalid hour is rejected`() {
        // Hour = 24 (byte 5, invalid)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x18, 0x3B, 0x3B, 0x03, 0x00,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    @Test
    fun `time payload with invalid weekday is rejected`() {
        // Weekday = 8 (byte 8, invalid, must be 1-7)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x08, 0x00,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    @Test
    fun `time payload with invalid state byte is rejected`() {
        // State = 2 (byte 9, invalid, must be 0=set or 1=query)
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x02,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateTimePayload(payload)
        }
    }

    // ==================== Weather Payload Tests ====================

    @Test
    fun `valid weather payload passes validation`() {
        // Clear conditions, 21°C
        val payload =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x00,
                0x15,
            )
        BlePayloadValidator.validateWeatherPayload(payload) // Should not throw
    }

    @Test
    fun `weather payload with negative temperature passes validation`() {
        // Foggy, -1°C (0xFF = -1 in two's complement)
        val payload =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x12,
                0x00,
                0xFF.toByte(),
            )
        BlePayloadValidator.validateWeatherPayload(payload) // Should not throw
    }

    @Test
    fun `weather payload with wrong size is rejected`() {
        // 8 bytes instead of 7
        val payload =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x00,
                0x15,
                0x00,
            )
        assertThrows(BleProtocolException.InvalidPayloadSize::class.java) {
            BlePayloadValidator.validateWeatherPayload(payload)
        }
    }

    @Test
    fun `weather payload with wrong header is rejected`() {
        // Bytes 0-3: 31 01 01 00 (last byte wrong)
        val payload =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x00,
                0x00,
                0x00,
                0x15,
            )
        assertThrows(BleProtocolException.InvalidHeader::class.java) {
            BlePayloadValidator.validateWeatherPayload(payload)
        }
    }

    // ==================== Notification Payload Tests ====================

    @Test
    fun `valid notification payload passes validation`() {
        // Icon 0 + "ABCD" (4 chars = 8 bytes UTF16 BE)
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )
        BlePayloadValidator.validateNotificationPayload(payload) // Should not throw
    }

    @Test
    fun `valid notification payload with icon 8 passes validation`() {
        // Icon 8 (LINE) + "Hello" (5 chars = 10 bytes UTF16 BE, total 14 bytes)
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x08, 0x0A,
                0x00, 0x48, 0x00, 0x65, 0x00, 0x6C, 0x00, 0x6C, 0x00, 0x6F,
            )
        BlePayloadValidator.validateNotificationPayload(payload) // Should not throw
    }

    @Test
    fun `notification payload with wrong head byte is rejected`() {
        // Byte 0 = 0x02 instead of 0x0C
        val payload =
            byteArrayOf(
                0x02, 0x00, 0x00, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )
        assertThrows(BleProtocolException.InvalidHeader::class.java) {
            BlePayloadValidator.validateNotificationPayload(payload)
        }
    }

    @Test
    fun `notification payload with invalid icon is rejected`() {
        // Icon = 9 (outside the 0-8 table)
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x09, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateNotificationPayload(payload)
        }
    }

    @Test
    fun `notification payload with invalid icon 1 is rejected`() {
        // Icon = 1 ("invalid") - field-verified as unusable by the display
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x01, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateNotificationPayload(payload)
        }
    }

    @Test
    fun `notification payload with size mismatch is rejected`() {
        // Length byte says 8 but total size is 13 (should be 12)
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44, 0x00,
            )
        assertThrows(BleProtocolException.InvalidPayloadSize::class.java) {
            BlePayloadValidator.validateNotificationPayload(payload)
        }
    }

    @Test
    fun `notification payload with odd length byte is rejected`() {
        // Length byte = 9 (odd, must be even for UTF16), total size 13
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x09,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44, 0x00,
            )
        assertThrows(BleProtocolException.InvalidFieldValue::class.java) {
            BlePayloadValidator.validateNotificationPayload(payload)
        }
    }

    // ==================== Generic Payload Tests ====================

    @Test
    fun `valid time payload passes generic validation`() {
        val payload =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x00,
            )
        BlePayloadValidator.validatePayload(payload) // Should not throw
    }

    @Test
    fun `valid weather payload passes generic validation`() {
        val payload =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x00,
                0x15,
            )
        BlePayloadValidator.validatePayload(payload) // Should not throw
    }

    @Test
    fun `valid notification payload passes generic validation`() {
        val payload =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )
        BlePayloadValidator.validatePayload(payload) // Should not throw
    }

    @Test
    fun `empty payload is rejected`() {
        val payload = byteArrayOf()
        assertThrows(BleProtocolException.InvalidPayloadSize::class.java) {
            BlePayloadValidator.validatePayload(payload)
        }
    }

    @Test
    fun `unknown head byte is rejected`() {
        val payload = byteArrayOf(0xFF.toByte())
        assertThrows(BleProtocolException.UnknownHeadByte::class.java) {
            BlePayloadValidator.validatePayload(payload)
        }
    }
}
