package com.example.smaclo.notification

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Result of evaluating one condition or rule against one entry (derived,
 * never stored - data-model.md).
 */
enum class RuleEvaluation {
    /** Condition result equals its expectation, or the rule's combinator holds. */
    SATISFIED,

    /** Condition result differs from its expectation, or the combinator does not hold. */
    NOT_SATISFIED,

    /** A REGEX pattern is syntactically invalid; the condition - and with it the
     *  whole rule - is skipped (FR-007, amended 007 FR-034). */
    INVALID,
}

/**
 * Pure match semantics for conditions and rules over history entries
 * (contracts C1, amended 007 FR-034).
 *
 * Never throws for user input: an uncompilable `REGEX` pattern maps to
 * [RuleEvaluation.INVALID].
 */
object NotificationRuleEvaluator {
    /**
     * Evaluate a single [condition] against [entry] per the C1 truth table.
     */
    fun evaluateCondition(
        entry: NotificationHistoryEntry,
        condition: RuleCondition,
    ): RuleEvaluation {
        val value = valueFor(entry, condition.target)
        val matched =
            when (condition.matcher) {
                MatchRule.Matcher.SUBSTRING -> value.contains(condition.pattern)
                MatchRule.Matcher.REGEX ->
                    try {
                        Pattern.compile(condition.pattern).matcher(value).find()
                    } catch (e: PatternSyntaxException) {
                        return RuleEvaluation.INVALID
                    }
            }

        val satisfied =
            when (condition.expectation) {
                MatchRule.Expectation.MUST_MATCH -> matched
                MatchRule.Expectation.MUST_NOT_MATCH -> !matched
            }
        return if (satisfied) RuleEvaluation.SATISFIED else RuleEvaluation.NOT_SATISFIED
    }

    /**
     * Evaluate [rule] against [entry]: every condition via
     * [evaluateCondition], then reduce via the combinator. Any INVALID
     * condition makes the whole rule INVALID (007 FR-034).
     */
    fun evaluate(
        entry: NotificationHistoryEntry,
        rule: MatchRule,
    ): RuleEvaluation {
        val results = rule.conditions.map { evaluateCondition(entry, it) }
        if (results.any { it == RuleEvaluation.INVALID }) {
            return RuleEvaluation.INVALID
        }
        return when (rule.combinator) {
            MatchRule.Combinator.ALL ->
                if (results.all { it == RuleEvaluation.SATISFIED }) RuleEvaluation.SATISFIED else RuleEvaluation.NOT_SATISFIED
            MatchRule.Combinator.ANY ->
                if (results.any { it == RuleEvaluation.SATISFIED }) RuleEvaluation.SATISFIED else RuleEvaluation.NOT_SATISFIED
        }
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
            MatchRule.Target.TITLE -> entry.title
            MatchRule.Target.BODY -> entry.body
        }
}
