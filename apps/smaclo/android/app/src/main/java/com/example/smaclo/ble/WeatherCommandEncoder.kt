package com.example.smaclo.ble

import com.example.smaclo.data.WeatherCondition
import com.example.smaclo.data.WeatherData

/** Exception thrown when weather payload encoding fails. */
class WeatherEncodingException(message: String) : Exception(message)

/**
 * Encodes weather data into the display's Weather Update Command payload.
 *
 * Payload format (contracts/ble-contracts.md Weather Update Command):
 * - Exactly 7 bytes
 * - Bytes 0-3: fixed header `31 01 01 01`
 * - Bytes 4-5: weatherCode (2-byte big-endian, 004 FR-021)
 * - Byte 6: temperature (signed byte, two's complement, -50°C to +60°C)
 *
 * Example: clear, 21°C -> `31 01 01 01 00 00 15`
 * Example: foggy, -1°C -> `31 01 01 01 00 12 FF`
 */
class WeatherCommandEncoder {
    /**
     * Encode a weather condition and temperature into a 7-byte payload.
     *
     * @param condition The weather condition to encode
     * @param temperatureCelsius Current temperature in Celsius (-50 to +60)
     * @return 7-byte payload
     * @throws WeatherEncodingException if temperature is out of range
     */
    fun encode(
        condition: WeatherCondition,
        temperatureCelsius: Int,
    ): ByteArray {
        if (temperatureCelsius < MIN_TEMPERATURE || temperatureCelsius > MAX_TEMPERATURE) {
            throw WeatherEncodingException(
                "Temperature $temperatureCelsius°C is outside valid range " +
                    "$MIN_TEMPERATURE°C to $MAX_TEMPERATURE°C",
            )
        }

        val weatherCodeBytes = WeatherCodeMapper.mapToBytes(condition)
        val temperatureByte = temperatureCelsius.toByte() // two's complement for negative values

        // Payload layout: [0] head, [1-3] sub-head/prefixes, [4-5] weatherCode BE, [6] temperature (signed, two's complement)
        return byteArrayOf(
            WEATHER_HEAD,
            SUB_HEAD,
            PREFIX_1,
            PREFIX_2,
            weatherCodeBytes[0],
            weatherCodeBytes[1],
            temperatureByte,
        )
    }

    /**
     * Encode a WeatherData object into a 7-byte payload.
     *
     * @param weatherData The weather data to encode
     * @return 7-byte payload
     * @throws WeatherEncodingException if temperature is out of range
     */
    fun encode(weatherData: WeatherData): ByteArray {
        return encode(weatherData.conditions, weatherData.temperature)
    }

    /**
     * Validate that a payload is a well-formed weather command.
     *
     * @param payload The payload to validate
     * @throws WeatherEncodingException if the payload is malformed
     */
    fun validate(payload: ByteArray) {
        if (payload.size != PAYLOAD_SIZE) {
            throw WeatherEncodingException(
                "Weather payload must be $PAYLOAD_SIZE bytes, got ${payload.size}",
            )
        }
        if (payload[0] != WEATHER_HEAD) {
            throw WeatherEncodingException(
                "Weather payload head must be 0x31, got 0x${(payload[0].toInt() and 0xFF).toString(16)}",
            )
        }
        if (payload[1] != SUB_HEAD || payload[2] != PREFIX_1 || payload[3] != PREFIX_2) {
            throw WeatherEncodingException(
                "Weather payload prefix must be 01 01 01, got " +
                    "${payload[1]}, ${payload[2]}, ${payload[3]}",
            )
        }
        val temp = payload[6].toInt().coerceIn(MIN_TEMPERATURE, MAX_TEMPERATURE)
        if (temp < MIN_TEMPERATURE || temp > MAX_TEMPERATURE) {
            throw WeatherEncodingException(
                "Temperature byte out of range: ${payload[6]}",
            )
        }
    }

    companion object {
        /** Payload size: exactly 7 bytes. */
        const val PAYLOAD_SIZE = 7

        /** [0] head = WEATHER (0x31). */
        const val WEATHER_HEAD: Byte = 0x31

        /** [1] subHead = 1. */
        const val SUB_HEAD: Byte = 0x01

        /** [2] fixed prefix byte 1. */
        const val PREFIX_1: Byte = 0x01

        /** [3] fixed prefix byte 2. */
        const val PREFIX_2: Byte = 0x01

        /** Minimum valid temperature (°C). */
        const val MIN_TEMPERATURE = -50

        /** Maximum valid temperature (°C). */
        const val MAX_TEMPERATURE = 60
    }
}
