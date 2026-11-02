package com.example.smaclo.ble

import java.util.Locale

/**
 * Protocol-level exceptions for BLE payload validation.
 *
 * Thrown when a payload does not match the fixed protocol structures
 * documented in contracts/ble-contracts.md.
 */
sealed class BleProtocolException(
    message: String,
) : Exception(message) {
    /**
     * Payload size did not match the expected size for the given type.
     *
     * @property expected The expected size (or minimum size when [isMinimum] is true)
     * @property actual The actual payload size
     * @property type The protocol type ("time", "weather", "notification", "unknown")
     * @property isMinimum When true, [expected] is a minimum size rather than an exact size
     */
    data class InvalidPayloadSize(
        val expected: Int,
        val actual: Int,
        val type: String,
        val isMinimum: Boolean = false,
    ) : BleProtocolException(
            if (isMinimum) {
                "$type payload too small: expected at least $expected bytes, got $actual"
            } else {
                "$type payload must be $expected bytes, got $actual"
            },
        )

    /**
     * A header byte did not match the expected value.
     *
     * @property expected The expected byte value
     * @property actual The actual byte value
     * @property position The byte position in the payload
     * @property type The protocol type ("time", "weather", "notification", "unknown")
     */
    data class InvalidHeader(
        val expected: Int,
        val actual: Int,
        val position: Int,
        val type: String,
    ) : BleProtocolException(
            "$type payload header mismatch at position $position: expected 0x" +
                String.format(Locale.ROOT, "%02X, got 0x%02X", expected, actual),
        )

    /**
     * A field value violated a protocol constraint.
     *
     * @property field The name of the invalid field
     * @property value The invalid value
     * @property constraint A human-readable description of the violated constraint
     */
    data class InvalidFieldValue(
        val field: String,
        val value: Int,
        val constraint: String,
    ) : BleProtocolException(
            "Invalid $field value $value: $constraint",
        )

    /**
     * The head byte did not match any known protocol.
     *
     * @property actual The actual head byte value
     */
    data class UnknownHeadByte(
        val actual: Int,
    ) : BleProtocolException(
            String.format(Locale.ROOT, "Unknown head byte 0x%02X", actual),
        )
}
