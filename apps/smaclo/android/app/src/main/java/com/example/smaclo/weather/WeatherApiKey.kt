package com.example.smaclo.weather

/**
 * Pure helper for resolving the OpenWeatherMap API key (FR-009).
 *
 * Resolution order (shared by MainActivity's foreground weather job and
 * SyncAlarmReceiver's background alarm job):
 * 1. Runtime-stored key (`AppSettings.openWeatherMapApiKey`) if it is usable
 * 2. Build-time default from `R.string.openweathermap_api_key`
 * 3. null when neither is usable (weather fetch is then skipped, logged)
 *
 * Blank input and the build-time `YOUR_API_KEY_HERE` placeholder are never
 * considered usable keys.
 */
object WeatherApiKey {
    /** Build-time placeholder shipped in `res/values/strings.xml`. */
    const val PLACEHOLDER = "YOUR_API_KEY_HERE"

    /**
     * Normalize raw key input: trim surrounding whitespace and reject
     * blank/placeholder values.
     *
     * @param raw raw key as entered by the user or read from storage
     * @return the trimmed usable key, or null when the input is not usable
     */
    fun normalize(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        return if (trimmed.isEmpty() || trimmed == PLACEHOLDER) null else trimmed
    }

    /**
     * Resolve the effective API key from the runtime-stored value and the
     * build-time default.
     *
     * @param stored runtime-stored key (may be null)
     * @param builtIn build-time default from `strings.xml` (may be null)
     * @return the first usable key, or null when neither is usable
     */
    fun resolve(
        stored: String?,
        builtIn: String?,
    ): String? = normalize(stored) ?: normalize(builtIn)

    /**
     * Whether any usable API key is available.
     *
     * @param stored runtime-stored key (may be null)
     * @param builtIn build-time default from `strings.xml` (may be null)
     * @return true when [resolve] would return a key
     */
    fun isConfigured(
        stored: String?,
        builtIn: String?,
    ): Boolean = resolve(stored, builtIn) != null
}
