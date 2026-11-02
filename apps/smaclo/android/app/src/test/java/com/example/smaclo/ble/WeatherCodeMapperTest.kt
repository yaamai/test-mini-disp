package com.example.smaclo.ble

import com.example.smaclo.data.WeatherCondition
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WeatherCodeMapper contract (004 FR-021): codes are carried big-endian on
 * the wire, and the hex-string form is the plain code value.
 */
class WeatherCodeMapperTest {
    @Test
    fun `mapToBytes is big-endian high byte first`() {
        assertArrayEquals(
            byteArrayOf(0x00, 0x12),
            WeatherCodeMapper.mapToBytes(WeatherCondition.FOGGY),
        )
        assertArrayEquals(
            byteArrayOf(0x00, 0x35),
            WeatherCodeMapper.mapToBytes(WeatherCondition.HAZE),
        )
    }

    @Test
    fun `mapFromBytes decodes big-endian`() {
        assertEquals(
            WeatherCondition.FOGGY,
            WeatherCodeMapper.mapFromBytes(byteArrayOf(0x00, 0x12)),
        )
        assertEquals(
            WeatherCondition.UNKNOWN,
            WeatherCodeMapper.mapFromBytes(byteArrayOf(0x00, 0x7F)),
        )
    }

    @Test
    fun `toHexCode is the code value hex and round-trips through mapFromCode`() {
        assertEquals("0035", WeatherCodeMapper.mapToCode(WeatherCondition.HAZE))
        assertEquals(WeatherCondition.HAZE, WeatherCodeMapper.mapFromCode("0035"))
        assertTrue(WeatherCodeMapper.isValidCode("0012"))
        assertEquals(WeatherCondition.FOGGY, WeatherCodeMapper.mapFromCode("0012"))
    }
}
