package com.example.smaclo.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Contract test for TimeCommandEncoder.
 *
 * Asserts that the encoder produces exactly the bytes defined in
 * contracts/ble-contracts.md Time Sync Command.
 *
 * Device-verified layout (physical display, validation run 2026-10-17):
 * fields begin at byte 2 - there is NO state byte before the year.
 * The display parsed the previous `02 01 00 YY ...` layout one byte off
 * (it showed hour = day, minute = hour, date fell back to 01/01).
 *
 * - [0] head `02`, [1] subHead `01`
 * - [2] year - 2000, [3] month, [4] day, [5] hour, [6] minute, [7] second
 * - [8] weekday (1=Sunday ... 7=Saturday)
 * - [9] state (0=set, 1=query)
 *
 * - Dec 31, 2024 23:59:59 Tuesday -> `02 01 18 0C 1F 17 3B 3B 03 00`
 * - Jan 1, 2025 00:00:00 Wednesday -> `02 01 19 01 01 00 00 00 04 00`
 */
class TimeCommandEncoderContractTest {
    private val encoder = TimeCommandEncoder()

    // ==================== Contract Examples ====================

    @Test
    fun `Dec 31 2024 23_59_59 Tuesday encodes to 02 01 18 0C 1F 17 3B 3B 03 00`() {
        // 2024-12-31 was a Tuesday (weekday=3)
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2024, 12, 31, 23, 59, 59),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        val expected =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1F, 0x17, 0x3B, 0x3B, 0x03, 0x00,
            )

        assertEquals("Payload size must be exactly 10 bytes", 10, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `Dec 29 2024 23_59_59 Sunday encodes to 02 01 18 0C 1D 17 3B 3B 01 00`() {
        // 2024-12-29 was a Sunday (weekday=1)
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2024, 12, 29, 23, 59, 59),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        val expected =
            byteArrayOf(
                0x02, 0x01, 0x18, 0x0C, 0x1D, 0x17, 0x3B, 0x3B, 0x01, 0x00,
            )

        assertEquals("Payload size must be exactly 10 bytes", 10, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `Jan 1 2025 00_00_00 Wednesday encodes to 02 01 19 01 01 00 00 00 04 00`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2025, 1, 1, 0, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        val expected =
            byteArrayOf(
                0x02, 0x01, 0x19, 0x01, 0x01, 0x00, 0x00, 0x00, 0x04, 0x00,
            )

        assertEquals("Payload size must be exactly 10 bytes", 10, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    // ==================== Byte Position Tests ====================

    @Test
    fun `byte 0 is always TIME_HEAD 0x02`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(0x02, payload[0].toInt() and 0xFF)
    }

    @Test
    fun `byte 1 is always TIME_SUB_HEAD 0x01`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(0x01, payload[1].toInt() and 0xFF)
    }

    @Test
    fun `byte 9 is 0x00 for set time`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encodeSetTime(dateTime)

        assertEquals(0x00, payload[9].toInt() and 0xFF)
    }

    @Test
    fun `byte 9 is 0x01 for query time`() {
        val payload = encoder.encodeQueryTime()

        assertEquals(0x01, payload[9].toInt() and 0xFF)
    }

    @Test
    fun `byte 2 is year minus 2000`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2030, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(30, payload[2].toInt() and 0xFF) // 2030 - 2000 = 30
    }

    @Test
    fun `byte 3 is month 1-12`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 7, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(7, payload[3].toInt() and 0xFF)
    }

    @Test
    fun `byte 4 is day 1-31`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 25, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(25, payload[4].toInt() and 0xFF)
    }

    @Test
    fun `byte 5 is hour 0-23`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 14, 30, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(14, payload[5].toInt() and 0xFF)
    }

    @Test
    fun `byte 6 is minute 0-59`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 45, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(45, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `byte 7 is second 0-59`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 30),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(30, payload[7].toInt() and 0xFF)
    }

    // ==================== Weekday Encoding Tests ====================

    @Test
    fun `weekday Sunday encodes to 1`() {
        // 2026-06-14 is a Sunday
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 14, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(1, payload[8].toInt() and 0xFF)
    }

    @Test
    fun `weekday Monday encodes to 2`() {
        // 2026-06-15 is a Monday
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(2, payload[8].toInt() and 0xFF)
    }

    @Test
    fun `weekday Wednesday encodes to 4`() {
        // 2026-06-17 is a Wednesday
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 17, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(4, payload[8].toInt() and 0xFF)
    }

    @Test
    fun `weekday Saturday encodes to 7`() {
        // 2026-06-20 is a Saturday
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 20, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(7, payload[8].toInt() and 0xFF)
    }

    // ==================== Time Zone Handling Tests ====================

    @Test
    fun `encoder resolves to device local time`() {
        // Create a ZonedDateTime in UTC, but encoder should use system default zone
        val utcDateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(utcDateTime)

        // The encoder should convert to system default zone
        val expectedLocal = utcDateTime.withZoneSameInstant(ZoneId.systemDefault())

        assertEquals(expectedLocal.hour, payload[5].toInt() and 0xFF)
        assertEquals(expectedLocal.minute, payload[6].toInt() and 0xFF)
        assertEquals(expectedLocal.second, payload[7].toInt() and 0xFF)
    }

    // ==================== Edge Cases ====================

    @Test
    fun `midnight encodes correctly`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 0, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(0, payload[5].toInt() and 0xFF) // hour = 0
        assertEquals(0, payload[6].toInt() and 0xFF) // minute = 0
        assertEquals(0, payload[7].toInt() and 0xFF) // second = 0
    }

    @Test
    fun `end of day encodes correctly`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2026, 6, 15, 23, 59, 59),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(23, payload[5].toInt() and 0xFF)
        assertEquals(59, payload[6].toInt() and 0xFF)
        assertEquals(59, payload[7].toInt() and 0xFF)
    }

    @Test
    fun `leap day Feb 29 encodes correctly`() {
        // 2028 is a leap year
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2028, 2, 29, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(28, payload[2].toInt() and 0xFF) // year offset: 2028 - 2000 = 28
        assertEquals(2, payload[3].toInt() and 0xFF) // month: February
        assertEquals(29, payload[4].toInt() and 0xFF) // day: 29
    }

    // ==================== Year Boundary Tests ====================

    @Test
    fun `year 2000 encodes to offset 0`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2000, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(0, payload[2].toInt() and 0xFF)
    }

    @Test
    fun `year 2099 encodes to offset 99`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2099, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        val payload = encoder.encode(dateTime)

        assertEquals(99, payload[2].toInt() and 0xFF)
    }

    // ==================== Validation Error Tests ====================

    @Test
    fun `year before 2000 throws exception`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(1999, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        assertThrows(TimeEncodingException::class.java) {
            encoder.encode(dateTime)
        }
    }

    @Test
    fun `year after 2099 throws exception`() {
        val dateTime =
            ZonedDateTime.of(
                LocalDateTime.of(2100, 6, 15, 12, 0, 0),
                ZoneId.of("UTC"),
            )

        assertThrows(TimeEncodingException::class.java) {
            encoder.encode(dateTime)
        }
    }
}
