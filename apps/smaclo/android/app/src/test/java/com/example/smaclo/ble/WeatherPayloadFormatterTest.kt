package com.example.smaclo.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * RED tests for rendering the transmitted weather payload on the weather card
 * (003 FR-013). Payload examples come from contracts/ble-contracts.md.
 * Bytes 4-5 carry the weather code big-endian (004 FR-021).
 */
class WeatherPayloadFormatterTest {
    @Test
    fun `clear 21C decodes to summary line`() {
        val payload = byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x00, 21)
        val rendered = WeatherPayloadFormatter.format(payload)
        assertEquals("21°C · Clear (code 0x0000)", rendered.summaryLine)
    }

    @Test
    fun `foggy minus one C decodes with sign and BE code`() {
        val payload = byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x12, 0xFF.toByte())
        val rendered = WeatherPayloadFormatter.format(payload)
        assertEquals("-1°C · Foggy (code 0x0012)", rendered.summaryLine)
    }

    @Test
    fun `cloudy 25C decodes from BE payload`() {
        val payload = byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x01, 25)
        val rendered = WeatherPayloadFormatter.format(payload)
        assertEquals("25°C · Cloudy (code 0x0001)", rendered.summaryLine)
        assertEquals("31 01 01 01 00 01 19", rendered.payloadHex)
    }

    @Test
    fun `payload hex is uppercase spaced wire bytes`() {
        val payload = byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x00, 21)
        val rendered = WeatherPayloadFormatter.format(payload)
        assertEquals("31 01 01 01 00 00 15", rendered.payloadHex)
    }

    @Test
    fun `unknown condition still renders with code`() {
        val payload = byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x7F, 5)
        val rendered = WeatherPayloadFormatter.format(payload)
        assertEquals("5°C · Unknown (code 0x007F)", rendered.summaryLine)
    }

    @Test
    fun `formatHex parses the stored hex string`() {
        val fromHex = WeatherPayloadFormatter.formatHex("31 01 01 01 00 00 15")
        val fromBytes =
            WeatherPayloadFormatter.format(byteArrayOf(0x31, 0x01, 0x01, 0x01, 0x00, 0x00, 21))
        assertEquals(fromBytes, fromHex)
    }

    @Test
    fun `formatHex returns null for malformed input`() {
        assertNull(WeatherPayloadFormatter.formatHex("not hex"))
        assertNull(WeatherPayloadFormatter.formatHex("31 01"))
        assertNull(WeatherPayloadFormatter.formatHex(""))
    }

    @Test
    fun `format rejects payloads of the wrong size`() {
        assertThrows(IllegalArgumentException::class.java) {
            WeatherPayloadFormatter.format(byteArrayOf(0x31, 0x01))
        }
    }
}
