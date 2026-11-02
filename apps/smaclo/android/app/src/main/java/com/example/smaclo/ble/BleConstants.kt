package com.example.smaclo.ble

import java.util.UUID

/**
 * BLE protocol constants for the smaclo display.
 *
 * All BLE commands MUST use the display's fixed protocol.
 * No arbitrary BLE structures are permitted (commercial product constraint).
 */
object BleConstants {
    /** Service UUID used as scan filter to identify the display. */
    val SERVICE_UUID: UUID = UUID.fromString("BF400001-DFE4-4CE7-AC84-75737BE65351")

    /** Write Characteristic UUID - all BLE writes target this characteristic. */
    val WRITE_CHARACTERISTIC_UUID: UUID = UUID.fromString("BF400002-DFE4-4CE7-AC84-75737BE65351")

    /** Time sync payload size in bytes. */
    const val TIME_PAYLOAD_SIZE = 10

    /** Weather update payload size in bytes. */
    const val WEATHER_PAYLOAD_SIZE = 7

    /** Minimum notification payload size in bytes (4 header + minimum message). */
    const val NOTIFICATION_MIN_PAYLOAD_SIZE = 12

    /** Notification payload header size in bytes (head, subHead, icon, length). */
    const val NOTIFICATION_HEADER_SIZE = 4

    // Time command constants
    const val TIME_HEAD = 0x02
    const val TIME_SUB_HEAD = 0x01
    const val TIME_STATE_SET = 0x00
    const val TIME_STATE_QUERY = 0x01

    // Weather command constants
    const val WEATHER_HEAD = 0x31
    const val WEATHER_SUB_HEAD = 0x01
    const val WEATHER_FIXED_BYTE_2 = 0x01
    const val WEATHER_FIXED_BYTE_3 = 0x01

    // Notification command constants
    const val NOTIFICATION_HEAD = 0x0C
    const val NOTIFICATION_SUB_HEAD = 0x00

    /** UTF-16 bytes per character (2 bytes per code unit, endianness independent). */
    const val UTF16_BYTES_PER_CHAR = 2

    /** Maximum year offset from 2000 (0-99, representing 2000-2099). */
    const val MAX_YEAR_OFFSET = 99

    /** Year base (subtract from actual year to get protocol year offset). */
    const val YEAR_BASE = 2000
}
