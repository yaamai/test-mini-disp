package com.example.smaclo.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Contract test for NotificationCommandEncoder.
 *
 * Asserts that the encoder produces exactly the bytes defined in
 * contracts/ble-contracts.md Notification Transfer Command:
 *
 * - icon 0 + "ABCD" -> `0c 00 00 08 00 41 00 42 00 43 00 44`
 * - icon 0 + "Hello" -> `0c 00 00 0a 00 48 00 65 00 6c 00 6c 00 6f`
 * - payload size = 4 + UTF16 byte count (minimum 12 bytes, short messages padded with spaces)
 *
 * Message characters are transmitted as UTF-16 **big-endian** code units
 * (high byte first): 'A' -> `00 41` (device field-verified; see the contract's
 * Validation section).
 */
class NotificationCommandEncoderContractTest {
    private val encoder = NotificationCommandEncoder()

    // ==================== Contract Examples ====================

    @Test
    fun `icon 0 plus ABCD encodes to 0c 00 00 08 00 41 00 42 00 43 00 44`() {
        val payload = encoder.encode(icon = 0, message = "ABCD")

        // UTF16 BE: 'A'=0x0041 -> 00 41, 'B'=0x0042 -> 00 42, etc.
        val expected =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x08,
                0x00, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44,
            )

        assertEquals("Payload size must be 12 bytes", 12, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `icon 0 plus Hello encodes to 0c 00 00 0a 00 48 00 65 00 6c 00 6c 00 6f`() {
        val payload = encoder.encode(icon = 0, message = "Hello")

        val expected =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x0A,
                0x00, 0x48, 0x00, 0x65, 0x00, 0x6C, 0x00, 0x6C, 0x00, 0x6F,
            )

        assertEquals("Payload size must be 14 bytes", 14, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `short message is padded with spaces to the 12-byte minimum`() {
        // "Hi" is 2 chars = 4 message bytes -> padded with 2 spaces to 4 chars = 8 bytes
        val payload = encoder.encode(icon = 0, message = "Hi")

        val expected =
            byteArrayOf(
                0x0C, 0x00, 0x00, 0x08,
                0x00, 0x48, 0x00, 0x69, 0x00, 0x20, 0x00, 0x20,
            )

        assertEquals("Padded payload must be 12 bytes", 12, payload.size)
        assertArrayEquals("Short messages must be space-padded", expected, payload)
    }

    // ==================== Header Tests ====================

    @Test
    fun `byte 0 is always NOTIFICATION_HEAD 0x0c`() {
        val payload = encoder.encode(icon = 0, message = "Test")

        assertEquals(0x0C, payload[0].toInt() and 0xFF)
    }

    @Test
    fun `byte 1 is always NOTIFICATION_SUB_HEAD 0x00`() {
        val payload = encoder.encode(icon = 0, message = "Test")

        assertEquals(0x00, payload[1].toInt() and 0xFF)
    }

    // ==================== Icon Tests ====================

    @Test
    fun `icon 0 is encoded correctly`() {
        val payload = encoder.encode(icon = 0, message = "Test")

        assertEquals(0, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `icon 2 (Whatsapp) is encoded correctly`() {
        val payload = encoder.encode(icon = 2, message = "Test")

        assertEquals(2, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `icon 8 (LINE) is encoded correctly`() {
        val payload = encoder.encode(icon = 8, message = "Test")

        assertEquals(8, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `invalid icon 9 is rejected`() {
        assertThrows(NotificationEncodingException::class.java) {
            encoder.encode(icon = 9, message = "Test")
        }
    }

    @Test
    fun `negative icon is rejected`() {
        assertThrows(NotificationEncodingException::class.java) {
            encoder.encode(icon = -1, message = "Test")
        }
    }

    // ==================== Length Byte Tests ====================

    @Test
    fun `length byte equals UTF16 byte count`() {
        // "Hello" = 5 chars = 10 bytes UTF16 (above the 4-char minimum, no padding)
        val payload = encoder.encode(icon = 0, message = "Hello")

        assertEquals(10, payload[3].toInt() and 0xFF)
    }

    @Test
    fun `length byte for 4-char message is 8`() {
        val payload = encoder.encode(icon = 0, message = "ABCD")

        assertEquals(8, payload[3].toInt() and 0xFF)
    }

    @Test
    fun `length byte for 5-char message is 10`() {
        val payload = encoder.encode(icon = 0, message = "Hello")

        assertEquals(10, payload[3].toInt() and 0xFF)
    }

    @Test
    fun `length byte is always even`() {
        val messages = listOf("A", "AB", "ABC", "ABCD", "ABCDE")

        messages.forEach { message ->
            val payload = encoder.encode(icon = 0, message = message)
            val length = payload[3].toInt() and 0xFF
            assertEquals(
                "Length for '$message' must be even",
                0,
                length % 2,
            )
        }
    }

    // ==================== Payload Size Tests ====================

    @Test
    fun `payload size equals 4 plus length byte`() {
        val message = "Hello World" // 11 chars = 22 bytes
        val payload = encoder.encode(icon = 0, message = message)

        val lengthByte = payload[3].toInt() and 0xFF
        assertEquals("Payload size must be 4 + length", 4 + lengthByte, payload.size)
    }

    @Test
    fun `minimum payload size is 12 bytes for 4-char message`() {
        // 4 chars minimum, length byte = 8
        val payload = encoder.encode(icon = 0, message = "Test")

        assertEquals("Minimum payload size is 12", 12, payload.size)
    }

    // ==================== UTF16 BE Encoding Tests ====================

    @Test
    fun `ASCII characters are encoded as UTF16 BE`() {
        // 'A' = 0x0041 in UTF16, BE = 00 41
        val payload = encoder.encode(icon = 0, message = "A")

        // Positions 4-5: UTF16 BE for 'A'
        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x41, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `multiple ASCII characters are encoded correctly`() {
        // "AB" -> 00 41 00 42
        val payload = encoder.encode(icon = 0, message = "AB")

        assertEquals(0x00, payload[4].toInt() and 0xFF) // 'A' high
        assertEquals(0x41, payload[5].toInt() and 0xFF) // 'A' low
        assertEquals(0x00, payload[6].toInt() and 0xFF) // 'B' high
        assertEquals(0x42, payload[7].toInt() and 0xFF) // 'B' low
    }

    @Test
    fun `Japanese characters are encoded as UTF16 BE`() {
        // 'あ' = U+3042, BE = 30 42
        val payload = encoder.encode(icon = 0, message = "あ")

        assertEquals(0x30, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x42, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `emoji characters are encoded correctly`() {
        // '😀' = U+1F600 (surrogate pair in UTF16 = 4 bytes), padded with 2 spaces to the 8-byte minimum
        val payload = encoder.encode(icon = 0, message = "😀")

        assertEquals("Emoji (4B) + 2 spaces (4B) = 8 message bytes", 8, payload[3].toInt() and 0xFF)
        assertEquals("Total payload = 4 header + 8 message = 12 bytes", 12, payload.size)
    }

    @Test
    fun `emoji surrogate pair is big-endian D8 3D DE 00`() {
        // '😀' = U+1F600 -> high surrogate D83D, low surrogate DE00, transmitted high byte first
        val payload = encoder.encode(icon = 0, message = "😀")

        assertEquals(0xD8, payload[4].toInt() and 0xFF)
        assertEquals(0x3D, payload[5].toInt() and 0xFF)
        assertEquals(0xDE, payload[6].toInt() and 0xFF)
        assertEquals(0x00, payload[7].toInt() and 0xFF)
    }

    // ==================== Edge Cases ====================

    @Test
    fun `empty message is space-padded to the minimum valid payload`() {
        // Empty message is padded with 4 spaces to reach the 8-message-byte minimum
        val payload = encoder.encode(icon = 0, message = "")

        assertEquals("Header + padded message = 12 bytes", 12, payload.size)
        assertEquals(8, payload[3].toInt() and 0xFF) // length = 8 (4 spaces)
    }

    @Test
    fun `single character message is space-padded to the 12-byte minimum`() {
        val payload = encoder.encode(icon = 0, message = "X")

        assertEquals("4 header + 8 padded message = 12 bytes", 12, payload.size)
        assertEquals(8, payload[3].toInt() and 0xFF) // length = 8 ("X" + 3 spaces)
    }

    @Test
    fun `long message produces correct size`() {
        val message = "A".repeat(100) // 100 chars = 200 bytes
        val payload = encoder.encode(icon = 0, message = message)

        assertEquals("4 + 200 = 204 bytes", 204, payload.size)
        assertEquals(200, payload[3].toInt() and 0xFF)
    }

    // ==================== All Icons Test ====================

    @Test
    fun `all transmissible icons can be encoded`() {
        for (icon in listOf(0, 2, 3, 4, 5, 6, 7, 8)) {
            val payload = encoder.encode(icon = icon, message = "Test")
            assertEquals("Icon $icon should be encoded", icon, payload[2].toInt() and 0xFF)
        }
    }

    @Test
    fun `invalid icon 1 is rejected`() {
        // Icon 1 (invalid) is not accepted by the display - field-verified
        assertThrows(NotificationEncodingException::class.java) {
            encoder.encode(icon = 1, message = "Test")
        }
    }

    // ==================== Summary Icon Override (FR-010) ====================

    @Test
    fun `summary explicit icon overrides package mapping`() {
        // sourcePackage is unmapped (fallback icon 1); the rule chose LINE (8)
        val summary =
            com.example.smaclo.data.NotificationSummary.create(
                title = "Hi",
                body = "there",
                sourcePackage = "com.example.app",
                icon = 8,
            )

        val payload = encoder.encode(summary)

        assertEquals("Rule icon (8) must win over the package mapping", 8, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `summary without icon uses package mapping`() {
        val summary =
            com.example.smaclo.data.NotificationSummary.create(
                title = "Hi",
                body = "there",
                sourcePackage = "jp.naver.line.android",
            )

        val payload = encoder.encode(summary)

        assertEquals(8, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `summary icon outside transmissible range is rejected at construction`() {
        assertThrows(IllegalArgumentException::class.java) {
            com.example.smaclo.data.NotificationSummary.create(
                title = "Hi",
                body = "there",
                icon = 9,
            )
        }
    }

    @Test
    fun `summary invalid icon 1 is rejected at construction`() {
        assertThrows(IllegalArgumentException::class.java) {
            com.example.smaclo.data.NotificationSummary.create(
                title = "Hi",
                body = "there",
                icon = 1,
            )
        }
    }

    // ==================== Custom message format (003 FR-017) ====================

    private fun decodedMessage(payload: ByteArray): String {
        val length = payload[3].toInt() and 0xFF
        return Utf16BeCodec.decode(payload.copyOfRange(4, 4 + length)).trimEnd()
    }

    @Test
    fun `summary customMessage replaces the default title body formatting`() {
        val summary =
            com.example.smaclo.data.NotificationSummary.create(
                title = "Order shipped",
                body = "Arrives tomorrow",
                sourcePackage = "com.example.shop",
                customMessage = "Shop update",
            )

        assertEquals("Shop update", decodedMessage(encoder.encode(summary)))
    }

    @Test
    fun `summary blank customMessage falls back to default formatting`() {
        val summary =
            com.example.smaclo.data.NotificationSummary.create(
                title = "Order shipped",
                body = "Arrives tomorrow",
                sourcePackage = "com.example.shop",
                customMessage = "   ",
            )

        assertEquals("Order shipped: Arrives tomorrow", decodedMessage(encoder.encode(summary)))
    }

    @Test
    fun `summary without customMessage keeps default formatting`() {
        val summary =
            com.example.smaclo.data.NotificationSummary.create(
                title = "Order shipped",
                body = "Arrives tomorrow",
                sourcePackage = "com.example.shop",
            )

        assertEquals("Order shipped: Arrives tomorrow", decodedMessage(encoder.encode(summary)))
    }
}
