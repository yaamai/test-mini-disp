package com.example.smaclo.ble

/**
 * Validates BLE payloads against the display's fixed protocol.
 *
 * Enforces the exact byte structures documented in contracts/ble-contracts.md.
 * Throws [BleProtocolException] on any deviation from the expected format.
 *
 * Protocol constraints:
 * - Time payload: exactly 10 bytes, byte 0 = 0x02, fields start at byte 2,
 *   state byte at byte 9 (device-verified layout)
 * - Weather payload: exactly 7 bytes, bytes 0-3 = 31 01 01 01
 * - Notification payload: >= 12 bytes, starts with 0c 00 00
 */
object BlePayloadValidator {
    /**
     * Validate a time sync payload.
     *
     * @param payload The raw payload bytes to validate
     * @throws BleProtocolException if the payload doesn't match the time protocol
     */
    @Throws(BleProtocolException::class)
    fun validateTimePayload(payload: ByteArray) {
        requireSize(payload, BleConstants.TIME_PAYLOAD_SIZE, "time")
        requireByte(payload, 0, BleConstants.TIME_HEAD, "time")
        requireByte(payload, 1, BleConstants.TIME_SUB_HEAD, "time")

        requireRange(payload, 2, 0, BleConstants.MAX_YEAR_OFFSET, "year_offset", "must be 0-99")
        requireRange(payload, 3, 1, 12, "month", "must be 1-12")
        requireRange(payload, 4, 1, 31, "day", "must be 1-31")
        requireRange(payload, 5, 0, 23, "hour", "must be 0-23")
        requireRange(payload, 6, 0, 59, "minute", "must be 0-59")
        requireRange(payload, 7, 0, 59, "second", "must be 0-59")
        requireRange(payload, 8, 1, 7, "weekday", "must be 1-7 (1=Sunday, 7=Saturday)")

        val state = byteAt(payload, 9)
        if (state != BleConstants.TIME_STATE_SET && state != BleConstants.TIME_STATE_QUERY) {
            throw BleProtocolException.InvalidFieldValue(
                field = "time_state",
                value = state,
                constraint = "must be 0 (set) or 1 (query)",
            )
        }
    }

    /**
     * Validate a weather update payload.
     *
     * @param payload The raw payload bytes to validate
     * @throws BleProtocolException if the payload doesn't match the weather protocol
     */
    @Throws(BleProtocolException::class)
    fun validateWeatherPayload(payload: ByteArray) {
        requireSize(payload, BleConstants.WEATHER_PAYLOAD_SIZE, "weather")

        // Bytes 0-3: fixed header 31 01 01 01
        val expectedHeader =
            byteArrayOf(
                BleConstants.WEATHER_HEAD.toByte(),
                BleConstants.WEATHER_SUB_HEAD.toByte(),
                BleConstants.WEATHER_FIXED_BYTE_2.toByte(),
                BleConstants.WEATHER_FIXED_BYTE_3.toByte(),
            )

        for (i in expectedHeader.indices) {
            if (payload[i] != expectedHeader[i]) {
                throw BleProtocolException.InvalidHeader(
                    expected = expectedHeader[i].toInt() and 0xFF,
                    actual = payload[i].toInt() and 0xFF,
                    position = i,
                    type = "weather",
                )
            }
        }

        // Bytes 4-5: weatherCode (2-byte BE, 004 FR-021) - validated by WeatherCodeMapper
        // Byte 6: temperature (signed byte, any value is valid for the protocol range)
    }

    /**
     * Validate a notification payload.
     *
     * @param payload The raw payload bytes to validate
     * @throws BleProtocolException if the payload doesn't match the notification protocol
     */
    @Throws(BleProtocolException::class)
    fun validateNotificationPayload(payload: ByteArray) {
        if (payload.size < BleConstants.NOTIFICATION_MIN_PAYLOAD_SIZE) {
            throw BleProtocolException.InvalidPayloadSize(
                expected = BleConstants.NOTIFICATION_MIN_PAYLOAD_SIZE,
                actual = payload.size,
                type = "notification",
            )
        }

        if (payload[0].toInt() and 0xFF != BleConstants.NOTIFICATION_HEAD) {
            throw BleProtocolException.InvalidHeader(
                expected = BleConstants.NOTIFICATION_HEAD,
                actual = payload[0].toInt() and 0xFF,
                position = 0,
                type = "notification",
            )
        }

        // Byte 1: sub-head must be 0x00
        requireByte(payload, 1, BleConstants.NOTIFICATION_SUB_HEAD, "notification")

        // Byte 2: icon (transmissible values 0, 2-8; 1=invalid is rejected)
        val icon = byteAt(payload, 2)
        if (!NotificationIconMapper.isValidIcon(icon)) {
            throw BleProtocolException.InvalidFieldValue(
                field = "icon",
                value = icon,
                constraint = "must be ${NotificationIconMapper.MIN_ICON}-${NotificationIconMapper.MAX_ICON}",
            )
        }

        // Byte 3: UTF-16 byte length (must be even)
        val length = byteAt(payload, 3)
        if (length % 2 != 0) {
            throw BleProtocolException.InvalidFieldValue(
                field = "utf16_length",
                value = length,
                constraint = "must be even (UTF-16 pairs)",
            )
        }

        // Total size must equal header (4) + message bytes (length)
        if (payload.size != BleConstants.NOTIFICATION_HEADER_SIZE + length) {
            throw BleProtocolException.InvalidPayloadSize(
                expected = BleConstants.NOTIFICATION_HEADER_SIZE + length,
                actual = payload.size,
                type = "notification",
            )
        }
    }

    /**
     * Validate any payload by dispatching to the correct validator based on the head byte.
     *
     * @param payload The raw payload bytes to validate
     * @throws BleProtocolException if the payload doesn't match any known protocol
     */
    @Throws(BleProtocolException::class)
    fun validatePayload(payload: ByteArray) {
        if (payload.isEmpty()) {
            throw BleProtocolException.InvalidPayloadSize(
                expected = 1,
                actual = 0,
                type = "unknown",
            )
        }

        when (payload[0].toInt() and 0xFF) {
            BleConstants.TIME_HEAD -> validateTimePayload(payload)
            BleConstants.WEATHER_HEAD -> validateWeatherPayload(payload)
            BleConstants.NOTIFICATION_HEAD -> validateNotificationPayload(payload)
            else -> throw BleProtocolException.UnknownHeadByte(
                actual = payload[0].toInt() and 0xFF,
            )
        }
    }

    // ==================== Private Helpers ====================

    private fun byteAt(
        payload: ByteArray,
        index: Int,
    ): Int = payload[index].toInt() and 0xFF

    private fun requireSize(
        payload: ByteArray,
        expected: Int,
        type: String,
    ) {
        if (payload.size != expected) {
            throw BleProtocolException.InvalidPayloadSize(
                expected = expected,
                actual = payload.size,
                type = type,
            )
        }
    }

    private fun requireByte(
        payload: ByteArray,
        index: Int,
        expected: Int,
        type: String,
    ) {
        val actual = byteAt(payload, index)
        if (actual != expected) {
            throw BleProtocolException.InvalidHeader(
                expected = expected,
                actual = actual,
                position = index,
                type = type,
            )
        }
    }

    private fun requireRange(
        payload: ByteArray,
        index: Int,
        min: Int,
        max: Int,
        field: String,
        constraint: String,
    ) {
        val value = byteAt(payload, index)
        if (value < min || value > max) {
            throw BleProtocolException.InvalidFieldValue(
                field = field,
                value = value,
                constraint = constraint,
            )
        }
    }
}
