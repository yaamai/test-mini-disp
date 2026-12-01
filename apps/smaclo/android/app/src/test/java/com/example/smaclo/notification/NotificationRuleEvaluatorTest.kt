package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for the pure rule evaluator (T012, amended 007 FR-034):
 * per-condition C1 truth table (all targets/matchers/expectations), the
 * ALL/ANY combinator reduction, and INVALID propagation from any condition
 * to the whole rule.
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

    private fun condition(
        target: MatchRule.Target = MatchRule.Target.CONTENT,
        matcher: MatchRule.Matcher = MatchRule.Matcher.SUBSTRING,
        pattern: String = "x",
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
    ): RuleCondition =
        RuleCondition(
            target = target,
            matcher = matcher,
            pattern = pattern,
            expectation = expectation,
        )

    private fun rule(
        conditions: List<RuleCondition>,
        combinator: MatchRule.Combinator = MatchRule.Combinator.ALL,
    ): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            conditions = conditions,
            combinator = combinator,
        )

    // --- Per-condition truth table (contracts C1) --------------------------

    @Test
    fun substringMustMatchSatisfiedWhenPresent() {
        val result =
            NotificationRuleEvaluator.evaluateCondition(
                entry(title = "SMACLO news", body = "x"),
                condition(pattern = "SMACLO"),
            )
        assertEquals(RuleEvaluation.SATISFIED, result)
    }

    @Test
    fun substringMustMatchNotSatisfiedWhenAbsent() {
        val result = NotificationRuleEvaluator.evaluateCondition(entry(), condition(pattern = "NOPE"))
        assertEquals(RuleEvaluation.NOT_SATISFIED, result)
    }

    @Test
    fun substringMustNotMatchInvertsTheResult() {
        val result =
            NotificationRuleEvaluator.evaluateCondition(
                entry(title = "contains AD here"),
                condition(pattern = "AD", expectation = MatchRule.Expectation.MUST_NOT_MATCH),
            )
        assertEquals(RuleEvaluation.NOT_SATISFIED, result)
    }

    @Test
    fun substringMustNotMatchSatisfiedWhenAbsent() {
        val result =
            NotificationRuleEvaluator.evaluateCondition(
                entry(),
                condition(pattern = "never-there", expectation = MatchRule.Expectation.MUST_NOT_MATCH),
            )
        assertEquals(RuleEvaluation.SATISFIED, result)
    }

    @Test
    fun regexFindsAnywhereInValue() {
        val result =
            NotificationRuleEvaluator.evaluateCondition(
                entry(title = "Order 1234 shipped"),
                condition(matcher = MatchRule.Matcher.REGEX, pattern = "Order (\\d+)"),
            )
        assertEquals(RuleEvaluation.SATISFIED, result)
    }

    @Test
    fun invalidRegexConditionIsInvalid() {
        val result =
            NotificationRuleEvaluator.evaluateCondition(
                entry(),
                condition(matcher = MatchRule.Matcher.REGEX, pattern = "[unclosed"),
            )
        assertEquals(RuleEvaluation.INVALID, result)
    }

    // --- Targets ------------------------------------------------------------

    @Test
    fun titleAndBodyTargetsMatchSeparately() {
        val e = entry(title = "Alpha", body = "Beta")

        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluateCondition(e, condition(MatchRule.Target.TITLE, pattern = "Alpha")),
        )
        assertEquals(
            RuleEvaluation.NOT_SATISFIED,
            NotificationRuleEvaluator.evaluateCondition(e, condition(MatchRule.Target.TITLE, pattern = "Beta")),
        )
        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluateCondition(e, condition(MatchRule.Target.BODY, pattern = "Beta")),
        )
    }

    @Test
    fun contentTargetIsTitleSpaceBody() {
        val e = entry(title = "Hello", body = "World")

        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluateCondition(e, condition(pattern = "Hello World")),
        )
    }

    @Test
    fun sourcePackageTargetMatchesPackage() {
        val e = entry(sourcePackage = "com.music.player")

        assertEquals(
            RuleEvaluation.SATISFIED,
            NotificationRuleEvaluator.evaluateCondition(
                e,
                condition(MatchRule.Target.SOURCE_PACKAGE, pattern = "com.music.player"),
            ),
        )
    }

    // --- Combinator reduction (007 FR-034) ----------------------------------

    @Test
    fun allIsSatisfiedOnlyWhenEveryConditionIs() {
        val r =
            rule(
                listOf(
                    condition(MatchRule.Target.SOURCE_PACKAGE, pattern = "com.example.app"),
                    condition(MatchRule.Target.TITLE, pattern = "Title"),
                    condition(MatchRule.Target.BODY, pattern = "NOPE"),
                ),
                MatchRule.Combinator.ALL,
            )

        assertEquals(RuleEvaluation.NOT_SATISFIED, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    @Test
    fun allSatisfiedWhenEveryConditionMatches() {
        val r =
            rule(
                listOf(
                    condition(MatchRule.Target.SOURCE_PACKAGE, pattern = "com.example.app"),
                    condition(MatchRule.Target.TITLE, pattern = "Title"),
                    condition(
                        MatchRule.Target.BODY,
                        pattern = "missing",
                        expectation = MatchRule.Expectation.MUST_NOT_MATCH,
                    ),
                ),
                MatchRule.Combinator.ALL,
            )

        assertEquals(RuleEvaluation.SATISFIED, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    @Test
    fun anyIsSatisfiedByASingleMatchingCondition() {
        val r =
            rule(
                listOf(
                    condition(pattern = "NOPE"),
                    condition(pattern = "Title"),
                    condition(pattern = "ALSO NOPE"),
                ),
                MatchRule.Combinator.ANY,
            )

        assertEquals(RuleEvaluation.SATISFIED, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    @Test
    fun anyIsNotSatisfiedWhenNoConditionMatches() {
        val r =
            rule(
                listOf(condition(pattern = "NOPE"), condition(pattern = "ALSO NOPE")),
                MatchRule.Combinator.ANY,
            )

        assertEquals(RuleEvaluation.NOT_SATISFIED, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    // --- INVALID propagation (007 FR-034) -----------------------------------

    @Test
    fun invalidConditionMakesWholeRuleInvalid() {
        val r =
            rule(
                listOf(
                    condition(pattern = "Title"),
                    condition(matcher = MatchRule.Matcher.REGEX, pattern = "[bad"),
                ),
            )

        assertEquals(RuleEvaluation.INVALID, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    @Test
    fun invalidConditionInvalidatesEvenAnOtherwiseSatisfiedAnyRule() {
        val r =
            rule(
                listOf(
                    condition(pattern = "Title"),
                    condition(matcher = MatchRule.Matcher.REGEX, pattern = "[bad"),
                ),
                MatchRule.Combinator.ANY,
            )

        assertEquals(RuleEvaluation.INVALID, NotificationRuleEvaluator.evaluate(entry(), r))
    }

    // --- User scenario: package AND not-contains AND not-contains ----------

    @Test
    fun packageAndTwoNotContainsExample() {
        val musicAd = entry(title = "Song - Ad break", sourcePackage = "com.music.player")
        val musicClean = entry(title = "Song title", sourcePackage = "com.music.player")
        val other = entry(title = "Song title", sourcePackage = "com.messaging")

        val r =
            rule(
                listOf(
                    condition(MatchRule.Target.SOURCE_PACKAGE, pattern = "com.music.player"),
                    condition(MatchRule.Target.CONTENT, pattern = "Ad", expectation = MatchRule.Expectation.MUST_NOT_MATCH),
                    condition(MatchRule.Target.CONTENT, pattern = "Spotify", expectation = MatchRule.Expectation.MUST_NOT_MATCH),
                ),
                MatchRule.Combinator.ALL,
            )

        assertEquals(RuleEvaluation.NOT_SATISFIED, NotificationRuleEvaluator.evaluate(musicAd, r))
        assertEquals(RuleEvaluation.SATISFIED, NotificationRuleEvaluator.evaluate(musicClean, r))
        assertEquals(RuleEvaluation.NOT_SATISFIED, NotificationRuleEvaluator.evaluate(other, r))
    }

    // --- Pattern syntax helper (contracts C4) -------------------------------

    @Test
    fun isValidPatternChecksRegexSyntax() {
        org.junit.Assert.assertTrue(NotificationRuleEvaluator.isValidPattern("Order (\\d+)"))
        org.junit.Assert.assertFalse(NotificationRuleEvaluator.isValidPattern("[unclosed"))
    }
}
