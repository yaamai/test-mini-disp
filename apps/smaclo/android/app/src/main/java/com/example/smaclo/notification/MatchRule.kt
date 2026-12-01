package com.example.smaclo.notification

import com.example.smaclo.ble.NotificationIconMapper
import java.util.UUID

/**
 * One atomic match condition of a rule (007 FR-034) - the pre-007 rule
 * field set, verbatim: which entry field, how to compare, and whether the
 * comparison must (not) hold.
 *
 * Trimming happens at the creation boundaries (store `create`, rule editor,
 * persistence decode) so the stored pattern is always trimmed; the init only
 * enforces non-blank and the length cap.
 *
 * @property target Which entry field to match: `CONTENT` (`title + " " + body`),
 *   `SOURCE_PACKAGE`, `TITLE` or `BODY`
 * @property matcher `REGEX` (find anywhere) or `SUBSTRING` (case-sensitive contains)
 * @property pattern Required, non-blank, at most [MatchRule.MAX_PATTERN_LENGTH] chars
 * @property expectation `MUST_MATCH` or `MUST_NOT_MATCH` (per-condition NOT)
 */
data class RuleCondition(
    val target: MatchRule.Target,
    val matcher: MatchRule.Matcher,
    val pattern: String,
    val expectation: MatchRule.Expectation,
) {
    init {
        require(pattern.isNotBlank()) { "Pattern must not be blank" }
        require(pattern.length <= MatchRule.MAX_PATTERN_LENGTH) {
            "Pattern must be at most ${MatchRule.MAX_PATTERN_LENGTH} characters, got ${pattern.length}"
        }
    }
}

/**
 * A user-defined match expectation over captured notifications (FR-003,
 * amended 007 FR-034): a non-empty list of [RuleCondition]s joined by one
 * [Combinator].
 *
 * There is no separate name: a rule is identified in the list by its first
 * condition's `target` + `pattern` (contracts C4, amended by 007).
 *
 * @property id Unique rule identifier
 * @property conditions Non-empty condition list; every condition's pattern is
 *   validated in [RuleCondition]
 * @property combinator `ALL` (AND: every condition must be satisfied) or
 *   `ANY` (OR: at least one)
 * @property icon Optional send-icon override (0 or 2-8 - the display rejects 1,
 *   FR-010); `null` = auto (from the source app). Never influences matching -
 *   applied only when this rule is satisfied and no earlier satisfied rule
 *   declares an icon.
 * @property format Optional message template (003 FR-017): trimmed, empty stored
 *   as `null`, at most [MAX_FORMAT_LENGTH] chars; never influences matching.
 */
data class MatchRule(
    val id: UUID,
    val conditions: List<RuleCondition>,
    val combinator: Combinator,
    val icon: Int? = null,
    val format: String? = null,
) {
    init {
        require(conditions.isNotEmpty()) { "Rule must have at least one condition" }
        require(icon == null || NotificationIconMapper.isValidIcon(icon)) {
            "Icon must be within ${NotificationIconMapper.MIN_ICON}-${NotificationIconMapper.MAX_ICON}, got $icon"
        }
        require(format == null || format.isNotBlank()) { "Format must not be blank" }
        require(format == null || format == format.trim()) { "Format must be trimmed" }
        require(format == null || format.length <= MAX_FORMAT_LENGTH) {
            "Format must be at most $MAX_FORMAT_LENGTH characters, got ${format?.length}"
        }
    }

    /**
     * Compact list/badge label: the first condition's pattern, plus `+N` when
     * more conditions follow (007 FR-035).
     */
    fun shortLabel(): String =
        if (conditions.size == 1) {
            conditions.first().pattern
        } else {
            "${conditions.first().pattern} +${conditions.size - 1}"
        }

    /** Which entry field a condition applies to (007: TITLE/BODY added). */
    enum class Target {
        CONTENT,
        SOURCE_PACKAGE,
        TITLE,
        BODY,
    }

    /** How the pattern is compared against the target value (contracts C1). */
    enum class Matcher {
        REGEX,
        SUBSTRING,
    }

    /** What counts as satisfaction per condition (contracts C1 truth table). */
    enum class Expectation {
        MUST_MATCH,
        MUST_NOT_MATCH,
    }

    /** How a rule reduces its condition results (007 FR-034). */
    enum class Combinator {
        /** AND - every condition must be satisfied. */
        ALL,

        /** OR - at least one condition must be satisfied. */
        ANY,
    }

    companion object {
        const val MAX_PATTERN_LENGTH = 200

        /** Same cap as patterns for format templates (003 FR-017). */
        const val MAX_FORMAT_LENGTH = 200

        /** Normalize a raw format value: trim and blank -> null (003 data-model). */
        fun normalizeFormat(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }
    }
}
