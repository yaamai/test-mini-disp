package com.example.smaclo.data

import com.example.smaclo.ble.NotificationIconMapper
import java.time.Instant
import java.util.UUID

/**
 * Represents a notification forwarded from the smartphone to the display.
 *
 * @property id Unique notification identifier
 * @property title Notification title (max 50 chars)
 * @property body Notification body/summary (max 200 chars)
 * @property timestamp When notification was sent
 * @property priority Priority level for display ordering
 * @property sourcePackage Android package name of the source app
 * @property icon Optional send-icon override (0 or 2-8 - the display rejects 1, FR-010); `null` = auto-mapped
 *   from [sourcePackage] at encode time
 * @property customMessage Optional pre-rendered message (003 FR-017); `null`/blank falls back to
 *   the default `title: body` formatting at encode time. Never persisted (transient per transfer).
 */
data class NotificationSummary(
    val id: UUID,
    val title: String,
    val body: String,
    val timestamp: Instant,
    val priority: Priority = Priority.MEDIUM,
    val sourcePackage: String? = null,
    val icon: Int? = null,
    val customMessage: String? = null,
) {
    init {
        require(title.length <= MAX_TITLE_LENGTH) {
            "Title must be at most $MAX_TITLE_LENGTH chars, got ${title.length}"
        }
        require(body.length <= MAX_BODY_LENGTH) {
            "Body must be at most $MAX_BODY_LENGTH chars, got ${body.length}"
        }
        require(icon == null || NotificationIconMapper.isValidIcon(icon)) {
            "Icon must be within ${NotificationIconMapper.MIN_ICON}-${NotificationIconMapper.MAX_ICON}, got $icon"
        }
    }

    /**
     * Priority level for display ordering.
     * High priority notifications are sent before medium/low.
     */
    enum class Priority {
        LOW,
        MEDIUM,
        HIGH,
        ;

        /**
         * Compare priorities: HIGH > MEDIUM > LOW.
         * Used for sorting the retry queue.
         */
        fun isHigherThan(other: Priority): Boolean {
            return this.ordinal > other.ordinal
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 50
        const val MAX_BODY_LENGTH = 200

        /**
         * Create a NotificationSummary with automatic truncation.
         */
        fun create(
            title: String,
            body: String,
            timestamp: Instant = Instant.now(),
            priority: Priority = Priority.MEDIUM,
            sourcePackage: String? = null,
            icon: Int? = null,
            customMessage: String? = null,
        ): NotificationSummary {
            return NotificationSummary(
                id = UUID.randomUUID(),
                title = title.take(MAX_TITLE_LENGTH),
                body = body.take(MAX_BODY_LENGTH),
                timestamp = timestamp,
                priority = priority,
                sourcePackage = sourcePackage,
                icon = icon,
                customMessage = customMessage,
            )
        }
    }
}
