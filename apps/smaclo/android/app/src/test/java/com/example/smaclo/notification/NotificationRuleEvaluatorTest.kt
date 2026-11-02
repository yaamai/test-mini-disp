package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for the pure rule evaluator (T012) implementing the FULL truth table of
 * contracts C1, including invalid-regex mapping to [RuleEvaluation.INVALID] (FR-007).
 */
class NotificationRuleEvaluatorTest {
    private fun entry(
        title: String = "Title",
        body: String = "Body",
        sourcePackage: String = "com.example.app",
    ): NotificationHistoryEntry =
        NotificationHistoryEntry.create(
            title = title,
            body = body,
            sourcePackage = sourcePackage,
            capturedAt = Instant.now(),
        )

    private fun rule(
        target: MatchRule.Target,
        matcher: MatchRule.Matcher,
        pattern: String,
        expectation: MatchRule.Expectation,
    ): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            target = target,
            matcher = matcher,
            pattern = pattern,
            expectation = expectation,
        )

    // --- Matcher semantics -------------------------------------------------

    @Test
    fun substringIsCaseSensitiveContains() {
        val value = entry(title = "SMACLO alert", body = "now")

        val hit =
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "SMACLO", MatchRule.Expectation.MUST_MATCH),
            )
        val missCase =
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "smaclo", MatchRule.Expectation.MUST_MATCH),
            )

        assertEquals("Case-sensitive contains must match", RuleEvaluation.SATISFIED, hit)
        assertEquals("Lower-case pattern must not match", RuleEvaluation.NOT_SATISFIED, missCase)
    }

    @Test
    fun regexUsesFindAnywhereNotFullMatch() {
        val value = entry(title = "prefix", body = "SMACLO suffix")

        val found =
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.REGEX, "SMACLO", MatchRule.Expectation.MUST_MATCH),
            )
        val partial =
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.REGEX, "prefix SMACLO", MatchRule.Expectation.MUST_MATCH),
            )
        val absent =
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.REGEX, "GONE", MatchRule.Expectation.MUST_MATCH),
            )

        assertEquals("Pattern found anywhere is a hit (find())", RuleEvaluation.SATISFIED, found)
        assertEquals("Substring of the value must be findable", RuleEvaluation.SATISFIED, partial)
        assertEquals("Absent pattern must not match", RuleEvaluation.NOT_SATISFIED, absent)
    }

    // --- Satisfaction matrix (C1 full truth table) -------------------------

    @Test
    fun satisfactionMatrixMustMatch() {
        val yes = entry(title = "Hello World", body = "")
        val no = entry(title = "Nothing", body = "here")

        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                yes,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "Hello", MatchRule.Expectation.MUST_MATCH),
            ),
        )
        assertEquals(
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluate(
                no,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "Hello", MatchRule.Expectation.MUST_MATCH),
            ),
        )
    }

    @Test
    fun satisfactionMatrixMustNotMatch() {
        val yes = entry(title = "Hello World", body = "")
        val no = entry(title = "Nothing", body = "here")

        assertEquals(
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluate(
                yes,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "Hello", MatchRule.Expectation.MUST_NOT_MATCH),
            ),
        )
        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                no,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "Hello", MatchRule.Expectation.MUST_NOT_MATCH),
            ),
        )
    }

    // --- Targets (C1 input values) ----------------------------------------

    @Test
    fun contentValuesAreTitleSpaceBody() {
        val value = entry(title = "Alpha", body = "Beta")

        assertEquals(
            "Hello World",
            entry(title = "Hello", body = "World").content,
        )
        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "Alpha Beta", MatchRule.Expectation.MUST_MATCH),
            ),
        )
        assertEquals(
            "Package must not satisfy a content rule",
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.SOURCE_PACKAGE, MatchRule.Matcher.SUBSTRING, "Alpha Beta", MatchRule.Expectation.MUST_MATCH),
            ),
        )
    }

    @Test
    fun sourcePackageTargetMatchesPackageName() {
        val value = entry(sourcePackage = "com.example.messaging")

        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(
                    MatchRule.Target.SOURCE_PACKAGE,
                    MatchRule.Matcher.SUBSTRING,
                    "com.example.messaging",
                    MatchRule.Expectation.MUST_MATCH,
                ),
            ),
        )
        assertEquals(
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(
                    MatchRule.Target.SOURCE_PACKAGE,
                    MatchRule.Matcher.REGEX,
                    "com\\.example\\.(?!messaging).*",
                    MatchRule.Expectation.MUST_MATCH,
                ),
            ),
        )
    }

    // --- Invalid regex (FR-007) -------------------------------------------

    @Test
    fun invalidRegexIsInvalidNeverThrows() {
        val value = entry(title = "Anything", body = "")

        for (expectation in MatchRule.Expectation.entries) {
            val result =
                NotificationRuleEvaluator.evaluate(
                    value,
                    rule(MatchRule.Target.CONTENT, MatchRule.Matcher.REGEX, "[", expectation),
                )
            assertEquals("Invalid regex must map to INVALID", RuleEvaluation.INVALID, result)
        }
    }

    @Test
    fun isValidPatternDetectsSyntax() {
        assertTrue(NotificationRuleEvaluator.isValidPattern("SMAC.*O"))
        assertFalse(NotificationRuleEvaluator.isValidPattern("["))
        assertFalse(NotificationRuleEvaluator.isValidPattern("(unclosed"))
    }

    // --- Empty/missing fields never crash ----------------------------------

    @Test
    fun emptyTitleAndBodyNeverCrash() {
        val value = entry(title = "", body = "")

        assertEquals(
            "Empty value with an expected pattern is NOT_SATISFIED for MUST_MATCH",
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "x", MatchRule.Expectation.MUST_MATCH),
            ),
        )
        assertEquals(
            "Empty value satisfies MUST_NOT_MATCH",
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                value,
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.REGEX, "x+", MatchRule.Expectation.MUST_NOT_MATCH),
            ),
        )
        assertEquals(
            "Whitespace-only value still evaluates",
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluate(
                entry(title = " ", body = ""),
                rule(MatchRule.Target.CONTENT, MatchRule.Matcher.SUBSTRING, "x", MatchRule.Expectation.MUST_NOT_MATCH),
            ),
        )
    }
}
