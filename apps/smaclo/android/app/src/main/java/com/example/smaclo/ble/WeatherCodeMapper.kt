package com.example.smaclo.ble

import com.example.smaclo.data.WeatherCondition

/**
 * Maps WeatherCondition enum values to the display's 2-byte big-endian protocol weatherCode.
 *
 * Uses the Chinese weather code system from contracts/ble-contracts.md:
 * - Single-byte codes are placed in the low byte of the 2-byte BE value
 * - High byte is always 0x00 and is transmitted first (004 FR-021)
 *
 * Example: HAZE (code 53 = 0x35) -> "00 35" -> weatherCode "0035"
 */
object WeatherCodeMapper {
    /**
     * Map a WeatherCondition to its 2-byte BE hex code string.
     *
     * @param condition The weather condition to map
     * @return 4-character hex string representing the code value (e.g. "0035")
     */
    fun mapToCode(condition: WeatherCondition): String {
        return condition.toHexCode()
    }

    /**
     * Map a WeatherCondition to its 2-byte big-endian byte array.
     *
     * @param condition The weather condition to map
     * @return 2-byte array [highByte, lowByte] in big-endian order
     */
    fun mapToBytes(condition: WeatherCondition): ByteArray {
        val code = condition.code
        val highByte = ((code shr 8) and 0xFF).toByte()
        val lowByte = (code and 0xFF).toByte()
        return byteArrayOf(highByte, lowByte)
    }

    /**
     * Map a hex code string back to a WeatherCondition.
     *
     * @param hexCode The 4-character hex string (e.g., "0000")
     * @return The matching WeatherCondition, or UNKNOWN if not found
     */
    fun mapFromCode(hexCode: String): WeatherCondition {
        return WeatherCondition.fromHexCode(hexCode)
    }

    /**
     * Map a 2-byte array back to a WeatherCondition.
     *
     * @param bytes The 2-byte array [highByte, lowByte] in big-endian order
     * @return The matching WeatherCondition, or UNKNOWN if not found
     */
    fun mapFromBytes(bytes: ByteArray): WeatherCondition {
        if (bytes.size < 2) return WeatherCondition.UNKNOWN
        val code = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        return WeatherCondition.fromCode(code)
    }

    /**
     * Get all supported weather conditions.
     *
     * @return List of all WeatherCondition values
     */
    fun getAllConditions(): List<WeatherCondition> {
        return WeatherCondition.entries.toList()
    }

    /**
     * Check if a hex code is valid (corresponds to a known condition).
     *
     * @param hexCode The 4-character hex string to check
     * @return true if the code maps to a known condition (not UNKNOWN)
     */
    fun isValidCode(hexCode: String): Boolean {
        return mapFromCode(hexCode) != WeatherCondition.UNKNOWN
    }
}
