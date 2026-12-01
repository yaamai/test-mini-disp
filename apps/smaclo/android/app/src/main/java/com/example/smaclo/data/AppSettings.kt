package com.example.smaclo.data

import android.content.Context
import android.content.SharedPreferences

/**
 * SharedPreferences store for app settings and pairing state.
 *
 * Stores:
 * - Paired display MAC address
 * - Time sync interval (default 10 minutes)
 * - Weather update interval (default 6 hours)
 * - OpenWeatherMap API key
 */
class AppSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Get the paired display's MAC address.
     * Returns null if no display has been paired.
     */
    var pairedDisplayAddress: String?
        get() = prefs.getString(KEY_DISPLAY_ADDRESS, null)
        set(value) {
            prefs.edit().apply {
                if (value != null) {
                    putString(KEY_DISPLAY_ADDRESS, value)
                } else {
                    remove(KEY_DISPLAY_ADDRESS)
                }
            }.apply()
        }

    /**
     * Time correction interval in minutes.
     * Default: 10 minutes (research.md decision 2).
     */
    var timeSyncIntervalMinutes: Int
        get() = prefs.getInt(KEY_TIME_SYNC_INTERVAL, DEFAULT_TIME_SYNC_INTERVAL_MINUTES)
        set(value) {
            require(value > 0) { "Time sync interval must be positive" }
            prefs.edit().putInt(KEY_TIME_SYNC_INTERVAL, value).apply()
        }

    /**
     * Weather update interval in hours.
     * Default: 6 hours (FR-006).
     */
    var weatherUpdateIntervalHours: Int
        get() = prefs.getInt(KEY_WEATHER_UPDATE_INTERVAL, DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
        set(value) {
            require(value > 0) { "Weather update interval must be positive" }
            prefs.edit().putInt(KEY_WEATHER_UPDATE_INTERVAL, value).apply()
        }

    /**
     * OpenWeatherMap API key.
     */
    var openWeatherMapApiKey: String?
        get() = prefs.getString(KEY_OPENWEATHERMAP_API_KEY, null)
        set(value) {
            prefs.edit().apply {
                if (value != null) {
                    putString(KEY_OPENWEATHERMAP_API_KEY, value)
                } else {
                    remove(KEY_OPENWEATHERMAP_API_KEY)
                }
            }.apply()
        }

    /**
     * Whether automatic BLE connects are suspended after a manual disconnect
     * (003 FR-011). While true, the foreground service and the periodic
     * time-sync/weather jobs skip connecting; cleared by a user-driven
     * reconnect (Sync now / device selection).
     */
    var autoConnectSuspended: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT_SUSPENDED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CONNECT_SUSPENDED, value).apply()
        }

    /**
     * Packages excluded at capture time while [blockedPackagesFilterEnabled]
     * (007 FR-036): exact package names, persisted; empty by default.
     */
    var blockedPackages: Set<String>
        get() = prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, value.toSet()).apply()
        }

    /**
     * Temporary master switch for the package filter (007 FR-036), default ON.
     * OFF keeps [blockedPackages] stored and lets everything through again -
     * the "hide it for now" escape hatch.
     */
    var blockedPackagesFilterEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLOCKED_PACKAGES_FILTER_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCKED_PACKAGES_FILTER_ENABLED, value).apply()
        }

    /**
     * Burst size N for the automatic reconnect after an unexpected drop
     * (008 FR-038/FR-039). `0` = Off (no burst; recovery rides the
     * time-sync alarm triggers). Allowed: 0/3/5/10, default 5; the getter
     * falls back to the default on any out-of-range stored value.
     */
    var reconnectAttempts: Int
        get() =
            prefs.getInt(KEY_RECONNECT_ATTEMPTS, DEFAULT_RECONNECT_ATTEMPTS)
                .let { if (it in RECONNECT_ATTEMPT_CHOICES) it else DEFAULT_RECONNECT_ATTEMPTS }
        set(value) {
            require(value in RECONNECT_ATTEMPT_CHOICES) {
                "Reconnect attempts must be one of $RECONNECT_ATTEMPT_CHOICES"
            }
            prefs.edit().putInt(KEY_RECONNECT_ATTEMPTS, value).apply()
        }

    /**
     * Base retry delay D in ms for the reconnect burst (008 FR-039):
     * delays are `D, 2D, 4D…` capped at 30 s. Allowed: 1000/2000/5000,
     * default 1000; the getter falls back on out-of-range stored values.
     */
    var reconnectBaseDelayMs: Long
        get() =
            prefs.getLong(KEY_RECONNECT_BASE_DELAY_MS, DEFAULT_RECONNECT_BASE_DELAY_MS)
                .let { if (it in RECONNECT_BASE_DELAY_CHOICES) it else DEFAULT_RECONNECT_BASE_DELAY_MS }
        set(value) {
            require(value in RECONNECT_BASE_DELAY_CHOICES) {
                "Reconnect base delay must be one of $RECONNECT_BASE_DELAY_CHOICES"
            }
            prefs.edit().putLong(KEY_RECONNECT_BASE_DELAY_MS, value).apply()
        }

    /**
     * Check if a display has been paired.
     */
    fun isDisplayPaired(): Boolean {
        return pairedDisplayAddress != null
    }

    /**
     * Clear all stored settings (used for unpairing or reset).
     */
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "smaclo_settings"

        private const val KEY_DISPLAY_ADDRESS = "paired_display_address"
        private const val KEY_TIME_SYNC_INTERVAL = "time_sync_interval_minutes"
        private const val KEY_WEATHER_UPDATE_INTERVAL = "weather_update_interval_hours"
        private const val KEY_OPENWEATHERMAP_API_KEY = "openweathermap_api_key"
        private const val KEY_AUTO_CONNECT_SUSPENDED = "auto_connect_suspended"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private const val KEY_BLOCKED_PACKAGES_FILTER_ENABLED = "blocked_packages_filter_enabled"
        private const val KEY_RECONNECT_ATTEMPTS = "reconnect_attempts"
        private const val KEY_RECONNECT_BASE_DELAY_MS = "reconnect_base_delay_ms"

        /** Default time correction interval: 10 minutes. */
        const val DEFAULT_TIME_SYNC_INTERVAL_MINUTES = 10

        /** Default weather update interval: 6 hours. */
        const val DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS = 6

        /** Allowed reconnect burst sizes (008 FR-039); index 0 = Off. */
        val RECONNECT_ATTEMPT_CHOICES = intArrayOf(0, 3, 5, 10)

        /** Default reconnect burst size. */
        const val DEFAULT_RECONNECT_ATTEMPTS = 5

        /** Allowed reconnect base delays in ms (008 FR-039). */
        val RECONNECT_BASE_DELAY_CHOICES = longArrayOf(1_000L, 2_000L, 5_000L)

        /** Default reconnect base delay: 1 s. */
        const val DEFAULT_RECONNECT_BASE_DELAY_MS = 1_000L
    }
}
