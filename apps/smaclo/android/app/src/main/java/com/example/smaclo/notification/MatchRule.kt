package com.example.smaclo.notification

import com.example.smaclo.ble.NotificationIconMapper
import java.util.UUID

/**
 * A user-defined match expectation over captured notifications (FR-003, data-model.md).
 *
 * There is no separate name: a rule is identified in the list by [target] + [pattern]
 * (contracts C4).
 *
 * @property id Unique rule identifier
 * @property target Which entry field to match: `CONTENT` (`title + " " + body`) or `SOURCE_PACKAGE`
 * @property matcher `REGEX` (find anywhere) or `SUBSTRING` (case-sensitive contains)
 * @property pattern Required, trimmed, non-empty, at most [MAX_PATTERN_LENGTH] chars
 * @property expectation `MUST_MATCH` or `MUST_NOT_MATCH`
 * @property icon Optional send-icon override (0 or 2-8 - the display rejects 1, FR-010); `null` = auto (from the
 *   source app). Never influences matching - applied only when this rule is satisfied
 *   and no earlier satisfied rule declares an icon.
 * @property format Optional message template (003 FR-017): trimmed, empty stored as `null`,
 *   at most [MAX_FORMAT_LENGTH] chars; never influences matching - rendered only when this
 *   rule is the first satisfied rule that declares a format
 */
data class MatchRule(
    val id: UUID,
    val target: Target,
    val matcher: Matcher,
    val pattern: String,
    val expectation: Expectation,
    val icon: Int? = null,
    val format: String? = null,
) {
    init {
        require(pattern.isNotBlank()) { "Pattern must not be blank" }
        require(pattern == pattern.trim()) { "Pattern must be trimmed" }
        require(pattern.length <= MAX_PATTERN_LENGTH) {
            "Pattern must be at most $MAX_PATTERN_LENGTH characters, got ${pattern.length}"
        }
        require(icon == null || NotificationIconMapper.isValidIcon(icon)) {
            "Icon must be within ${NotificationIconMapper.MIN_ICON}-${NotificationIconMapper.MAX_ICON}, got $icon"
        }
        require(format == null || format.isNotBlank()) { "Format must not be blank" }
        require(format == null || format == format.trim()) { "Format must be trimmed" }
        require(format == null || format.length <= MAX_FORMAT_LENGTH) {
            "Format must be at most $MAX_FORMAT_LENGTH characters, got ${format?.length}"
        }
    }

    /** Which entry field the rule applies to. */
    enum class Target {
        CONTENT,
        SOURCE_PACKAGE,
    }

    /** How the pattern is compared against the target value (contracts C1). */
    enum class Matcher {
        REGEX,
        SUBSTRING,
    }

    /** What counts as satisfaction (contracts C1 truth table). */
    enum class Expectation {
        MUST_MATCH,
        MUST_NOT_MATCH,
    }

    companion object {
        const val MAX_PATTERN_LENGTH = 200

        /** Same cap as patterns for format templates (003 FR-017). */
        const val MAX_FORMAT_LENGTH = 200

        /** Normalize a raw format value: trim and blank -> null (003 data-model). */
        fun normalizeFormat(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }
    }
}
