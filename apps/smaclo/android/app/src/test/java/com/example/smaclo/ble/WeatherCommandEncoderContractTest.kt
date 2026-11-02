package com.example.smaclo.ble

import com.example.smaclo.data.WeatherCondition
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Contract test for WeatherCommandEncoder.
 *
 * Asserts that the encoder produces exactly the bytes defined in
 * contracts/ble-contracts.md Weather Update Command:
 *
 * - clear, 21°C -> `31 01 01 01 00 00 15` (7 bytes)
 * - foggy, -1°C -> `31 01 01 01 00 12 FF` (7 bytes)
 *
 * Bytes 4-5 carry the weather code big-endian (004 FR-021).
 */
class WeatherCommandEncoderContractTest {
    private val encoder = WeatherCommandEncoder()

    // ==================== Contract Examples ====================

    @Test
    fun `clear 21C encodes to 31 01 01 01 00 00 15`() {
        val payload =
            encoder.encode(
                condition = WeatherCondition.CLEAR,
                temperatureCelsius = 21,
            )

        val expected =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x00,
                0x15,
            )

        assertEquals("Payload size must be exactly 7 bytes", 7, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `foggy -1C encodes to 31 01 01 01 00 12 FF`() {
        val payload =
            encoder.encode(
                condition = WeatherCondition.FOGGY,
                temperatureCelsius = -1,
            )

        val expected =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x12,
                0xFF.toByte(),
            )

        assertEquals("Payload size must be exactly 7 bytes", 7, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    @Test
    fun `cloudy 15C encodes to 31 01 01 01 00 01 0F`() {
        val payload =
            encoder.encode(
                condition = WeatherCondition.CLOUDY,
                temperatureCelsius = 15,
            )

        val expected =
            byteArrayOf(
                0x31,
                0x01,
                0x01,
                0x01,
                0x00,
                0x01,
                0x0F,
            )

        assertEquals("Payload size must be exactly 7 bytes", 7, payload.size)
        assertArrayEquals("Payload must match contract exactly", expected, payload)
    }

    // ==================== Header Tests ====================

    @Test
    fun `byte 0 is always WEATHER_HEAD 0x31`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, 20)

        assertEquals(0x31, payload[0].toInt() and 0xFF)
    }

    @Test
    fun `bytes 0-3 are always 31 01 01 01`() {
        val payload = encoder.encode(WeatherCondition.CLOUDY, 15)

        assertEquals(0x31, payload[0].toInt() and 0xFF)
        assertEquals(0x01, payload[1].toInt() and 0xFF)
        assertEquals(0x01, payload[2].toInt() and 0xFF)
        assertEquals(0x01, payload[3].toInt() and 0xFF)
    }

    // ==================== Weather Code Tests ====================

    @Test
    fun `clear condition encodes to weather code 0x0000`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, 20)

        // Bytes 4-5: 00 00 (big-endian)
        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x00, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `cloudy condition encodes to weather code 0x0001`() {
        val payload = encoder.encode(WeatherCondition.CLOUDY, 20)

        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x01, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `overcast condition encodes to weather code 0x0002`() {
        val payload = encoder.encode(WeatherCondition.OVERCAST, 20)

        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x02, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `foggy condition encodes to weather code 0x0012`() {
        val payload = encoder.encode(WeatherCondition.FOGGY, 20)

        // 0x12 = 18 decimal (foggy code)
        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x12, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `haze condition encodes to weather code 0x0035`() {
        val payload = encoder.encode(WeatherCondition.HAZE, 20)

        // 0x35 = 53 decimal (haze code)
        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x35, payload[5].toInt() and 0xFF) // low byte
    }

    @Test
    fun `unknown condition encodes to weather code 0x0063`() {
        val payload = encoder.encode(WeatherCondition.UNKNOWN, 20)

        // 0x63 = 99 decimal (unknown code)
        assertEquals(0x00, payload[4].toInt() and 0xFF) // high byte
        assertEquals(0x63, payload[5].toInt() and 0xFF) // low byte
    }

    // ==================== Temperature Tests ====================

    @Test
    fun `positive temperature 21 encodes to 0x15`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, 21)

        assertEquals(0x15, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `zero temperature encodes to 0x00`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, 0)

        assertEquals(0x00, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `negative temperature -1 encodes to 0xFF`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, -1)

        assertEquals(0xFF, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `negative temperature -2 encodes to 0xFE`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, -2)

        assertEquals(0xFE, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `negative temperature -50 encodes to 0xCE`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, -50)

        // -50 in two's complement: 256 - 50 = 206 = 0xCE
        assertEquals(0xCE, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `positive temperature 60 encodes to 0x3C`() {
        val payload = encoder.encode(WeatherCondition.CLEAR, 60)

        assertEquals(0x3C, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `maximum temperature 60 is valid`() {
        // Should not throw
        val payload = encoder.encode(WeatherCondition.CLEAR, 60)
        assertEquals(0x3C, payload[6].toInt() and 0xFF)
    }

    @Test
    fun `minimum temperature -50 is valid`() {
        // Should not throw
        val payload = encoder.encode(WeatherCondition.CLEAR, -50)
        assertEquals(0xCE, payload[6].toInt() and 0xFF)
    }

    // ==================== Validation Error Tests ====================

    @Test
    fun `temperature above 60 throws exception`() {
        assertThrows(WeatherEncodingException::class.java) {
            encoder.encode(WeatherCondition.CLEAR, 61)
        }
    }

    @Test
    fun `temperature below -50 throws exception`() {
        assertThrows(WeatherEncodingException::class.java) {
            encoder.encode(WeatherCondition.CLEAR, -51)
        }
    }

    // ==================== All Conditions Test ====================

    @Test
    fun `all weather conditions encode to valid codes`() {
        val conditions = WeatherCondition.entries

        conditions.forEach { condition ->
            val payload = encoder.encode(condition, 20)

            // Verify header
            assertEquals(0x31, payload[0].toInt() and 0xFF)
            assertEquals(0x01, payload[1].toInt() and 0xFF)
            assertEquals(0x01, payload[2].toInt() and 0xFF)
            assertEquals(0x01, payload[3].toInt() and 0xFF)

            // Verify weather code high byte is 0x00 (all current codes are single-byte)
            val weatherCodeHigh = payload[4].toInt() and 0xFF
            assertEquals(
                "Weather code high byte for $condition should be 0x00",
                0x00,
                weatherCodeHigh,
            )
        }
    }

    @Test
    fun `encode with WeatherData produces same result`() {
        val weatherData =
            com.example.smaclo.data.WeatherData(
                temperature = 21,
                conditions = WeatherCondition.CLEAR,
                timestamp = java.time.Instant.now(),
                location = "Test City",
                weatherCode = "0000",
            )

        val payload = encoder.encode(weatherData)

        val expected = encoder.encode(WeatherCondition.CLEAR, 21)
        assertArrayEquals("WeatherData encoding should match direct encoding", expected, payload)
    }
}
