package com.example.smaclo.log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory ring buffer of recent diagnostic log entries, rendered by LogActivity.
 *
 * Pure Kotlin (no Android dependencies) so it is unit-testable on the JVM.
 * [AppLogger] appends formatted entries; the UI observes [revision] to refresh.
 */
object DiagnosticsLog {
    /** Maximum retained entries; oldest entries are dropped beyond this. */
    const val MAX_ENTRIES = 500

    private val buffer = ArrayDeque<String>(MAX_ENTRIES)
    private val lock = Any()

    private val _revision = MutableStateFlow(0L)

    /** Monotonically increasing revision; collect this to refresh a log view. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    /** Append one formatted entry, dropping the oldest when at capacity. */
    fun append(entry: String) {
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
        }
        _revision.update { it + 1 }
    }

    /** Return a point-in-time copy of the retained entries, oldest first. */
    fun snapshot(): List<String> = synchronized(lock) { buffer.toList() }

    /** Drop all retained entries. */
    fun clear() {
        synchronized(lock) { buffer.clear() }
        _revision.update { it + 1 }
    }
}
