package com.example.smaclo.ble

import java.nio.charset.Charset

/**
 * Codec for encoding/decoding UTF-16 Big-Endian strings.
 *
 * The display protocol transmits notification message characters as UTF-16
 * code units in **high-byte-first (big-endian)** order - field-verified against
 * the physical display (LE payloads were accepted by the GATT stack but never
 * rendered by the firmware). Each character takes exactly 2 bytes (surrogate
 * pairs take 4).
 *
 * UTF-16 BE encoding:
 * - 'A' (U+0041) -> 00 41
 * - 'あ' (U+3042) -> 30 42
 * - '😀' (U+1F600) -> D8 3D DE 00 (surrogate pair, 4 bytes)
 */
object Utf16BeCodec {
    private val UTF16_BE: Charset = Charset.forName("UTF-16BE")

    /**
     * Encode a string to UTF-16 BE bytes.
     *
     * @param text The string to encode
     * @return UTF-16 BE byte array
     */
    fun encode(text: String): ByteArray = text.toByteArray(UTF16_BE)

    /**
     * Decode UTF-16 BE bytes to a string.
     *
     * @param bytes The UTF-16 BE byte array
     * @return Decoded string
     */
    fun decode(bytes: ByteArray): String = String(bytes, UTF16_BE)

    /**
     * Get the UTF-16 BE byte count for a string.
     *
     * This is the number of bytes the string will occupy when encoded,
     * which is used for the length byte in the notification protocol.
     *
     * @param text The string to measure
     * @return Byte count (character count × 2 for BMP, × 4 for surrogate pairs)
     */
    fun byteCount(text: String): Int = text.toByteArray(UTF16_BE).size

    /**
     * Get the character count for a string.
     *
     * This is the number of Unicode code points, which may differ from
     * the char count for strings with surrogate pairs (emoji).
     *
     * @param text The string to measure
     * @return Character (code point) count
     */
    fun charCount(text: String): Int = text.codePointCount(0, text.length)

    /**
     * Encode a single character to UTF-16 BE bytes.
     *
     * @param codePoint The Unicode code point to encode
     * @return UTF-16 BE bytes (2 bytes for BMP, 4 bytes for supplementary)
     */
    fun encodeCodePoint(codePoint: Int): ByteArray {
        return if (Character.isSupplementaryCodePoint(codePoint)) {
            // Supplementary characters need surrogate pair (4 bytes), high byte first
            val chars = Character.toChars(codePoint)
            val result = ByteArray(4)
            // High surrogate
            result[0] = ((chars[0].code shr 8) and 0xFF).toByte()
            result[1] = (chars[0].code and 0xFF).toByte()
            // Low surrogate
            result[2] = ((chars[1].code shr 8) and 0xFF).toByte()
            result[3] = (chars[1].code and 0xFF).toByte()
            result
        } else {
            // BMP characters need 2 bytes, high byte first
            val result = ByteArray(2)
            result[0] = ((codePoint shr 8) and 0xFF).toByte()
            result[1] = (codePoint and 0xFF).toByte()
            result
        }
    }
}
