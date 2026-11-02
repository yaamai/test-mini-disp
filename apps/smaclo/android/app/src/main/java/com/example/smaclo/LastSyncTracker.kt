package com.example.smaclo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

/**
 * Session-scoped record of the most recent sync attempt (004 FR-025).
 *
 * @property kind Whether the attempt was a time correction or a weather update
 * @property success Whether the attempt succeeded
 * @property detail TIME: synced instant (ISO-8601); WEATHER: `21°C Clear`-style summary; failures: error message
 * @property at When the attempt finished
 */
data class LastSyncRecord(
    val kind: Kind,
    val success: Boolean,
    val detail: String,
    val at: Instant,
) {
    /** Kind of sync job. */
    enum class Kind {
        /** Time correction command. */
        TIME,

        /** Weather update command. */
        WEATHER,
    }
}

/**
 * Holds the most recent [LastSyncRecord] per kind for the Home screen's
 * last-sync block (004 FR-025; separate slots per kind since 005 FR-029,
 * so a time sync and a weather update never overwrite each other).
 * In-memory only (same session-scoped policy as the diagnostics log).
 */
object LastSyncTracker {
    private val _time = MutableStateFlow<LastSyncRecord?>(null)
    private val _weather = MutableStateFlow<LastSyncRecord?>(null)

    /** Most recent time-correction attempt, or null this session. */
    val time: StateFlow<LastSyncRecord?> = _time.asStateFlow()

    /** Most recent weather-update attempt, or null this session. */
    val weather: StateFlow<LastSyncRecord?> = _weather.asStateFlow()

    /** Record a finished sync attempt in the slot matching its kind. */
    fun record(record: LastSyncRecord) {
        when (record.kind) {
            LastSyncRecord.Kind.TIME -> _time.value = record
            LastSyncRecord.Kind.WEATHER -> _weather.value = record
        }
    }

    /** Drop both slots (tests). */
    fun clear() {
        _time.value = null
        _weather.value = null
    }
}
