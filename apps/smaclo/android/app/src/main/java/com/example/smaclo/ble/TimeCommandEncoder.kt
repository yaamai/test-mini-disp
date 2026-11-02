package com.example.smaclo.ble

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoField

/** Exception thrown when time encoding fails. */
class TimeEncodingException(message: String) : Exception(message)

/**
 * Encodes a ZonedDateTime to the display's fixed 10-byte time sync protocol.
 *
 * Protocol format (from contracts/ble-contracts.md; layout verified against the
 * physical display during field validation - fields start at byte 2):
 * - Byte 0: `02` (TIME head)
 * - Byte 1: `01` (subHead)
 * - Byte 2: year - 2000 (0-99)
 * - Byte 3: month (1-12)
 * - Byte 4: day (1-31)
 * - Byte 5: hour (0-23)
 * - Byte 6: minute (0-59)
 * - Byte 7: second (0-59)
 * - Byte 8: weekday (1=Sunday, 2=Monday, ..., 7=Saturday)
 * - Byte 9: state (0=set, 1=query)
 *
 * Time zone handling: The protocol carries no time zone/offset field, so the encoder
 * resolves the supplied instant to device-local wall-clock time before extracting fields.
 */
class TimeCommandEncoder {
    /**
     * Encode a ZonedDateTime to a 10-byte time set command.
     *
     * @param dateTime The instant to encode (will be converted to device-local time)
     * @return 10-byte payload ready for BLE transmission
     * @throws TimeEncodingException if the date is outside the valid range (2000-2099)
     */
    @Throws(TimeEncodingException::class)
    fun encode(dateTime: ZonedDateTime): ByteArray {
        return encodeSetTime(dateTime)
    }

    /**
     * Encode a time set command (byte 2 = 0x00).
     *
     * @param dateTime The instant to encode (will be converted to device-local time)
     * @return 10-byte payload with state=set
     * @throws TimeEncodingException if the date is outside the valid range (2000-2099)
     */
    @Throws(TimeEncodingException::class)
    fun encodeSetTime(dateTime: ZonedDateTime): ByteArray {
        // Resolve to device-local wall-clock time
        val localDateTime = dateTime.withZoneSameInstant(ZoneId.systemDefault())

        return encodeInternal(localDateTime, BleConstants.TIME_STATE_SET)
    }

    /**
     * Encode a time query command (byte 2 = 0x01).
     *
     * @return 10-byte payload with state=query
     */
    fun encodeQueryTime(): ByteArray {
        // For query, we still need valid date fields, but they're ignored by the display
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        return encodeInternal(now, BleConstants.TIME_STATE_QUERY)
    }

    private fun encodeInternal(
        localDateTime: ZonedDateTime,
        state: Int,
    ): ByteArray {
        val year = localDateTime.year
        val month = localDateTime.monthValue
        val day = localDateTime.dayOfMonth
        val hour = localDateTime.hour
        val minute = localDateTime.minute
        val second = localDateTime.second

        // Validate year range (2000-2099)
        if (year < BleConstants.YEAR_BASE || year > BleConstants.YEAR_BASE + BleConstants.MAX_YEAR_OFFSET) {
            throw TimeEncodingException(
                "Year $year is outside valid range " +
                    "(${BleConstants.YEAR_BASE}-${BleConstants.YEAR_BASE + BleConstants.MAX_YEAR_OFFSET})",
            )
        }

        val yearOffset = year - BleConstants.YEAR_BASE

        // Convert DayOfWeek to protocol weekday (1=Sunday, ..., 7=Saturday)
        // Java DayOfWeek: MONDAY=1, TUESDAY=2, ..., SUNDAY=7
        // Protocol: SUNDAY=1, MONDAY=2, ..., SATURDAY=7
        val javaDayOfWeek = localDateTime.get(ChronoField.DAY_OF_WEEK)
        val protocolWeekday =
            when (javaDayOfWeek) {
                7 -> 1 // SUNDAY
                else -> javaDayOfWeek + 1 // MONDAY(1)->2, TUESDAY(2)->3, ..., SATURDAY(6)->7
            }

        return byteArrayOf(
            BleConstants.TIME_HEAD.toByte(),
            BleConstants.TIME_SUB_HEAD.toByte(),
            yearOffset.toByte(),
            month.toByte(),
            day.toByte(),
            hour.toByte(),
            minute.toByte(),
            second.toByte(),
            protocolWeekday.toByte(),
            state.toByte(),
        )
    }
}
