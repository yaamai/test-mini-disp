package com.example.smaclo.log

import android.util.Log
import com.example.smaclo.BuildConfig
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Structured logging wrapper for BLE operations and app events.
 *
 * Provides consistent log formatting with tag, level, timestamp, and hex payload dump
 * for protocol verification. Every entry is mirrored to [DiagnosticsLog] for the
 * in-app diagnostic view (LogActivity).
 */
object AppLogger {
    private const val DEFAULT_TAG = "Smaclo"
    private val DISPLAY_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    enum class Level {
        DEBUG,
        INFO,
        WARNING,
        ERROR,
    }

    /**
     * Log a debug message.
     */
    fun d(
        tag: String = DEFAULT_TAG,
        message: String,
    ) {
        record(Level.DEBUG, tag, message)
        if (BuildConfig.DEBUG) {
            Log.d(tag, message)
        }
    }

    /**
     * Log an info message.
     */
    fun i(
        tag: String = DEFAULT_TAG,
        message: String,
    ) {
        record(Level.INFO, tag, message)
        Log.i(tag, message)
    }

    /**
     * Log a warning message.
     */
    fun w(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
    ) {
        record(Level.WARNING, tag, message)
        if (throwable != null) {
            Log.w(tag, message, throwable)
        } else {
            Log.w(tag, message)
        }
    }

    /**
     * Log an error message.
     */
    fun e(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
    ) {
        record(Level.ERROR, tag, message)
        if (throwable != null) {
            Log.e(tag, message, throwable)
        } else {
            Log.e(tag, message)
        }
    }

    /** Mirror the entry into the in-memory [DiagnosticsLog] ring buffer. */
    private fun record(
        level: Level,
        tag: String,
        message: String,
    ) {
        val timestamp = LocalDateTime.now().format(DISPLAY_TIME_FORMAT)
        val label =
            when (level) {
                Level.DEBUG -> "D"
                Level.INFO -> "I"
                Level.WARNING -> "W"
                Level.ERROR -> "E"
            }
        DiagnosticsLog.append("$timestamp $label/$tag: $message")
    }

    /**
     * Log a BLE operation with hex payload dump for protocol verification.
     *
     * @param operation The BLE operation name (e.g., "TIME_SYNC", "WEATHER_UPDATE")
     * @param payload The raw payload bytes
     * @param success Whether the operation succeeded
     */
    fun logBleOperation(
        tag: String = DEFAULT_TAG,
        operation: String,
        payload: ByteArray,
        success: Boolean,
        errorMessage: String? = null,
    ) {
        val hexDump = payload.toHexDump()
        val status = if (success) "SUCCESS" else "FAILED"
        val message =
            buildString {
                append("BLE $operation [$status] ")
                append("size=${payload.size}B ")
                append("payload=$hexDump")
                if (errorMessage != null) {
                    append(" error=$errorMessage")
                }
            }

        if (success) {
            d(tag, message)
        } else {
            e(tag, message)
        }
    }

    /**
     * Log a BLE connection state change.
     */
    fun logConnectionState(
        tag: String = DEFAULT_TAG,
        deviceAddress: String,
        fromState: String,
        toState: String,
    ) {
        d(tag, "BLE connection $deviceAddress: $fromState -> $toState")
    }

    /**
     * Convert ByteArray to uppercase hex string with spaces.
     * Example: [0x02, 0x01, 0x00] -> "02 01 00"
     */
    private fun ByteArray.toHexDump(): String {
        return joinToString(separator = " ") { byte ->
            String.format(Locale.ROOT, "%02X", byte)
        }
    }

    /**
     * Convert ByteArray to compact hex string (no spaces).
     * Example: [0x02, 0x01, 0x00] -> "020100"
     */
    fun ByteArray.toHexString(): String {
        return joinToString(separator = "") { byte ->
            String.format(Locale.ROOT, "%02X", byte)
        }
    }

    /**
     * Convert hex string to ByteArray.
     * Example: "020100" -> [0x02, 0x01, 0x00]
     */
    fun String.hexToByteArray(): ByteArray {
        val cleanHex = replace(" ", "").uppercase()
        require(cleanHex.length % 2 == 0) { "Hex string must have even length" }
        return ByteArray(cleanHex.length / 2) { index ->
            cleanHex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
