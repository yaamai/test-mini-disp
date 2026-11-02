package com.example.smaclo.ble

/** Exception thrown when notification encoding fails. */
class NotificationEncodingException(message: String) : Exception(message)

/**
 * Encodes notification messages to the display's fixed notification protocol.
 *
 * Protocol format (from contracts/ble-contracts.md):
 * - Byte 0: `0c` (MESSAGE DATA head)
 * - Byte 1: `00` (subHead)
 * - Byte 2: icon (transmissible values 0, 2-8; 1=invalid is never sent, unmapped sources default to 0)
 * - Byte 3: message length in bytes (UTF16 byte count)
 * - Bytes 4+: message in UTF16 **big-endian** format (high byte first, field-verified)
 *
 * Example: icon 0 + "ABCD" -> `0c 00 00 08 00 41 00 42 00 43 00 44`
 * Example: icon 0 + "Hi" -> `0c 00 00 08 00 48 00 69 00 20 00 20` (padded to 12-byte minimum)
 */
class NotificationCommandEncoder {
    /**
     * Encode a notification message to a payload.
     *
     * @param icon Icon value (0 or 2-8; 1 is invalid and rejected by the display)
     * @param message The message to encode
     * @return Payload ready for BLE transmission
     * @throws NotificationEncodingException if icon is invalid
     */
    @Throws(NotificationEncodingException::class)
    fun encode(
        icon: Int,
        message: String,
    ): ByteArray {
        // Validate icon
        if (!NotificationIconMapper.isValidIcon(icon)) {
            throw NotificationEncodingException(
                "Icon value $icon is invalid, must be ${NotificationIconMapper.MIN_ICON}-${NotificationIconMapper.MAX_ICON}",
            )
        }

        // Pad short messages so the payload meets the 12-byte protocol minimum
        // (4 header bytes + at least 8 message bytes = 4 UTF-16 characters)
        var paddedMessage = message
        while (
            BleConstants.NOTIFICATION_HEADER_SIZE + Utf16BeCodec.encode(paddedMessage).size <
            BleConstants.NOTIFICATION_MIN_PAYLOAD_SIZE
        ) {
            paddedMessage += " "
        }

        // Encode message to UTF-16 big-endian
        val messageBytes = Utf16BeCodec.encode(paddedMessage)
        val lengthByte = messageBytes.size

        // Validate length byte fits in a single byte (0-255)
        if (lengthByte > 255) {
            throw NotificationEncodingException(
                "Message too long: $lengthByte bytes exceeds maximum 255",
            )
        }

        // Validate length byte is even (UTF16 = 2 bytes per code unit)
        if (lengthByte % 2 != 0) {
            throw NotificationEncodingException(
                "Message byte count $lengthByte is not even",
            )
        }

        // Build payload: 4 header bytes + message bytes
        val payload = ByteArray(BleConstants.NOTIFICATION_HEADER_SIZE + messageBytes.size)

        payload[0] = BleConstants.NOTIFICATION_HEAD.toByte()
        payload[1] = BleConstants.NOTIFICATION_SUB_HEAD.toByte()
        payload[2] = icon.toByte()
        payload[3] = lengthByte.toByte()

        // Copy message bytes
        messageBytes.copyInto(payload, BleConstants.NOTIFICATION_HEADER_SIZE)

        return payload
    }

    /**
     * Encode a NotificationSummary to a payload.
     *
     * Uses the source package to determine the icon, unless the summary carries an
     * explicit rule icon override (FR-010: [NotificationSummary.icon]).
     *
     * @param summary The notification summary to encode
     * @return Payload ready for BLE transmission
     */
    fun encode(summary: com.example.smaclo.data.NotificationSummary): ByteArray {
        val icon = summary.icon ?: NotificationIconMapper.mapPackageToIcon(summary.sourcePackage)
        val message = formatMessage(summary)
        return encode(icon, message)
    }

    /**
     * Format a notification summary into a display message.
     *
     * A non-blank [NotificationSummary.customMessage] (003 FR-017, already
     * rendered and capped by the rule formatter) replaces the default format;
     * otherwise title and body are combined, truncated to fit display limits.
     *
     * @param summary The notification summary
     * @return Formatted message string
     */
    private fun formatMessage(summary: com.example.smaclo.data.NotificationSummary): String {
        val custom = summary.customMessage
        if (!custom.isNullOrBlank()) {
            return custom
        }

        val title = summary.title.take(20)
        val body = summary.body.take(30)

        return when {
            title.isNotEmpty() && body.isNotEmpty() -> "$title: $body"
            title.isNotEmpty() -> title
            body.isNotEmpty() -> body
            else -> "Notification"
        }
    }
}
