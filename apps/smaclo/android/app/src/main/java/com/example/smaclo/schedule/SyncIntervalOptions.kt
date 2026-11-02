package com.example.smaclo.schedule

/**
 * Picker choices and bounds for the sync-interval settings screen
 * (005 FR-030, amended 006 FR-032): expanded presets plus custom values
 * inside fixed ranges. `timeSyncIndex`/`weatherUpdateIndex` return −1 when
 * a stored value is not a preset (the UI shows it as a custom row).
 */
object SyncIntervalOptions {
    /** Minimum time-correction interval, minutes. */
    const val TIME_SYNC_MIN_MINUTES = 1

    /** Maximum time-correction interval, minutes (24 h). */
    const val TIME_SYNC_MAX_MINUTES = 1440

    /** Minimum weather-update interval, hours. */
    const val WEATHER_UPDATE_MIN_HOURS = 1

    /** Maximum weather-update interval, hours (7 days). */
    const val WEATHER_UPDATE_MAX_HOURS = 168

    /** Time-correction presets offered on the settings screen, minutes. */
    val TIME_SYNC_PRESETS = listOf(1, 2, 5, 10, 15, 30, 60, 120, 240, 480, 1440)

    /** Weather-update presets offered on the settings screen, hours. */
    val WEATHER_UPDATE_PRESETS = listOf(1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168)

    /**
     * Preset index for a time-sync interval.
     *
     * @param minutes interval in minutes
     * @return index into [TIME_SYNC_PRESETS], or −1 for a custom value
     */
    fun timeSyncIndex(minutes: Int): Int = TIME_SYNC_PRESETS.indexOf(minutes)

    /**
     * Preset index for a weather-update interval.
     *
     * @param hours interval in hours
     * @return index into [WEATHER_UPDATE_PRESETS], or −1 for a custom value
     */
    fun weatherUpdateIndex(hours: Int): Int = WEATHER_UPDATE_PRESETS.indexOf(hours)

    /**
     * Clamp a time-sync interval into the allowed range.
     *
     * @param value interval in minutes
     * @return value coerced into [TIME_SYNC_MIN_MINUTES]..[TIME_SYNC_MAX_MINUTES]
     */
    fun clampTimeSyncMinutes(value: Int): Int = value.coerceIn(TIME_SYNC_MIN_MINUTES, TIME_SYNC_MAX_MINUTES)

    /**
     * Clamp a weather-update interval into the allowed range.
     *
     * @param hours interval in hours
     * @return value coerced into [WEATHER_UPDATE_MIN_HOURS]..[WEATHER_UPDATE_MAX_HOURS]
     */
    fun clampWeatherUpdateHours(hours: Int): Int = hours.coerceIn(WEATHER_UPDATE_MIN_HOURS, WEATHER_UPDATE_MAX_HOURS)
}
