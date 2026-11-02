package com.example.smaclo.ble

import com.example.smaclo.data.WeatherCondition
import java.util.Locale

/**
 * Rendering of the last transmitted weather payload for the weather card
 * (003 FR-013): the same content the BLE display received, decoded back to
 * temperature / condition / 2-byte code plus the raw payload hex.
 *
 * @property summaryLine Decoded line, e.g. `21°C · Clear (code 0x0000)`
 * @property payloadHex Uppercase spaced wire bytes, e.g. `31 01 01 01 00 00 15`
 */
data class RenderedWeatherPayload(
    val summaryLine: String,
    val payloadHex: String,
)

/**
 * Pure formatter turning a 7-byte weather payload (or its stored hex string)
 * into the weather card's "sent content" lines.
 */
object WeatherPayloadFormatter {
    /**
     * Decode a weather payload.
     *
     * @param payload The 7-byte payload exactly as written to the display
     * @return decoded summary line + payload hex
     * @throws IllegalArgumentException if the payload is not exactly [WeatherCommandEncoder.PAYLOAD_SIZE] bytes
     */
    fun format(payload: ByteArray): RenderedWeatherPayload {
        require(payload.size == WeatherCommandEncoder.PAYLOAD_SIZE) {
            "Weather payload must be ${WeatherCommandEncoder.PAYLOAD_SIZE} bytes, got ${payload.size}"
        }

        // Byte 6 is a signed (two's complement) temperature
        val temperature = payload[6].toInt()

        // Bytes 4-5 are the weather code in big-endian order (004 FR-021)
        val codeBytes = byteArrayOf(payload[4], payload[5])
        val codeValue =
            ((payload[4].toInt() and 0xFF) shl 8) or (payload[5].toInt() and 0xFF)
        val condition = WeatherCodeMapper.mapFromBytes(codeBytes)

        val summaryLine =
            String.format(
                Locale.ROOT,
                "%d°C · %s (code 0x%04X)",
                temperature,
                conditionLabel(condition),
                codeValue,
            )
        val payloadHex =
            payload.joinToString(separator = " ") { byte ->
                String.format(Locale.ROOT, "%02X", byte)
            }
        return RenderedWeatherPayload(summaryLine = summaryLine, payloadHex = payloadHex)
    }

    /**
     * Decode a stored payload hex string (as kept in WeatherStatus).
     *
     * @param hex Uppercase spaced hex, e.g. `31 01 01 01 00 00 15`
     * @return the rendered payload, or null when the input is not a well-formed payload hex
     */
    fun formatHex(hex: String): RenderedWeatherPayload? {
        val parts = hex.trim().split(Regex("\\s+"))
        val bytes = ByteArray(parts.size)
        for ((index, part) in parts.withIndex()) {
            if (part.length != 2) {
                return null
            }
            val value = part.toIntOrNull(16) ?: return null
            bytes[index] = value.toByte()
        }
        return runCatching { format(bytes) }.getOrNull()
    }

    /** Display label for a condition: `FOGGY` -> `Foggy` (same style as the UI). */
    private fun conditionLabel(condition: WeatherCondition): String =
        condition.name
            .lowercase()
            .replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
}
