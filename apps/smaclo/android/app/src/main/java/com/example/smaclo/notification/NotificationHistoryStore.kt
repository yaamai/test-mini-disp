package com.example.smaclo.notification

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Session-scoped notification history (research R2, contracts C2).
 *
 * In-memory only: cleared on app restart. Single-lock copy-on-write
 * [StateFlow] holding at most [CAPACITY] entries, newest first; appending entry 101
 * drops the oldest. Never persisted.
 */
object NotificationHistoryStore {
    const val CAPACITY = 100

    private val lock = Any()

    private val _entries = MutableStateFlow<List<NotificationHistoryEntry>>(emptyList())

    /** Captured entries of this session, newest first. */
    val entries: StateFlow<List<NotificationHistoryEntry>> = _entries.asStateFlow()

    /**
     * Append a captured entry. Enforces [CAPACITY] (drops the oldest when exceeded)
     * and exposes a fresh list instance on every capture (copy-on-write).
     */
    fun capture(entry: NotificationHistoryEntry) {
        synchronized(lock) {
            val next = ArrayList<NotificationHistoryEntry>(CAPACITY + 1)
            next.add(entry)
            next.addAll(_entries.value)
            _entries.value = if (next.size > CAPACITY) next.take(CAPACITY) else next
        }
    }

    /**
     * Clear all captured entries (app restart equivalent; used by tests).
     */
    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
    }
}
