package com.example.smaclo.notification

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Result of evaluating one rule against one entry (derived, never stored - data-model.md).
 */
enum class RuleEvaluation {
    /** Pattern result equals the rule's expectation. */
    SATISFIED,

    /** Pattern result differs from the rule's expectation. */
    NOT_SATISFIED,

    /** Rule pattern is a syntactically invalid regular expression; rule skipped (FR-007). */
    INVALID,
}

/**
 * Pure match semantics for rules over history entries (contracts C1).
 *
 * Never throws for user input: an uncompilable `REGEX` pattern maps to
 * [RuleEvaluation.INVALID].
 */
object NotificationRuleEvaluator {
    /**
     * Evaluate [rule] against [entry] per the C1 truth table.
     */
    fun evaluate(
        entry: NotificationHistoryEntry,
        rule: MatchRule,
    ): RuleEvaluation {
        val value = valueFor(entry, rule.target)
        val matched =
            when (rule.matcher) {
                MatchRule.Matcher.SUBSTRING -> value.contains(rule.pattern)
                MatchRule.Matcher.REGEX ->
                    try {
                        Pattern.compile(rule.pattern).matcher(value).find()
                    } catch (e: PatternSyntaxException) {
                        return RuleEvaluation.INVALID
                    }
            }

        val satisfied =
            when (rule.expectation) {
                MatchRule.Expectation.MUST_MATCH -> matched
                MatchRule.Expectation.MUST_NOT_MATCH -> !matched
            }
        return if (satisfied) RuleEvaluation.SATISFIED else RuleEvaluation.NOT_SATISFIED
    }

    /**
     * Live syntax check for a regular-expression pattern (contracts C4).
     */
    fun isValidPattern(pattern: String): Boolean =
        try {
            Pattern.compile(pattern)
            true
        } catch (e: PatternSyntaxException) {
            false
        }

    private fun valueFor(
        entry: NotificationHistoryEntry,
        target: MatchRule.Target,
    ): String =
        when (target) {
            MatchRule.Target.CONTENT -> entry.content
            MatchRule.Target.SOURCE_PACKAGE -> entry.sourcePackage
        }
}
