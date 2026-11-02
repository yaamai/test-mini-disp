package com.example.smaclo.notification

import java.time.Instant
import java.util.UUID

/**
 * One captured notification of the current session (data-model.md, contracts C2).
 *
 * @property id Unique capture identifier
 * @property title Notification title (max [MAX_TITLE_LENGTH] chars, display transfer limit)
 * @property body Notification body (max [MAX_BODY_LENGTH] chars, same limit as transfer)
 * @property sourcePackage Source app package of the notification (required)
 * @property capturedAt Epoch millis of the original notification post time
 */
data class NotificationHistoryEntry(
    val id: UUID,
    val title: String,
    val body: String,
    val sourcePackage: String,
    val capturedAt: Instant,
) {
    init {
        require(title.length <= MAX_TITLE_LENGTH) {
            "Title must be at most $MAX_TITLE_LENGTH characters, got ${title.length}"
        }
        require(body.length <= MAX_BODY_LENGTH) {
            "Body must be at most $MAX_BODY_LENGTH characters, got ${body.length}"
        }
        require(sourcePackage.isNotBlank()) {
            "Source package must not be blank"
        }
    }

    /** Content used for rule matching: `title + " " + body` (contracts C1). */
    val content: String
        get() = "$title $body"

    companion object {
        const val MAX_TITLE_LENGTH = 50
        const val MAX_BODY_LENGTH = 200

        /**
         * Create an entry with automatic truncation to the display transfer limits.
         */
        fun create(
            title: String,
            body: String,
            sourcePackage: String,
            capturedAt: Instant,
        ): NotificationHistoryEntry =
            NotificationHistoryEntry(
                id = UUID.randomUUID(),
                title = title.take(MAX_TITLE_LENGTH),
                body = body.take(MAX_BODY_LENGTH),
                sourcePackage = sourcePackage,
                capturedAt = capturedAt,
            )
    }
}
