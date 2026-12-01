package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for FR-010 (send-icon override): the resolver picks the icon of the
 * first satisfied rule that declares one, in rule order; otherwise the caller's
 * fallback (package-derived icon) is used. Satisfaction semantics stay exactly
 * those of contracts C1 - the icon is transmission decoration, never a match input.
 */
class NotificationIconResolverTest {
    @Before
    fun setUp() {
        NotificationRuleStore.clear()
    }

    private fun entry(
        title: String = "Hello",
        body: String = "World",
        sourcePackage: String = "com.example.app",
    ): NotificationHistoryEntry =
        NotificationHistoryEntry.create(
            title = title,
            body = body,
            sourcePackage = sourcePackage,
            capturedAt = Instant.now(),
        )

    private fun rule(
        pattern: String,
        icon: Int? = null,
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
    ): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            conditions =
                listOf(
                    RuleCondition(
                        target = MatchRule.Target.CONTENT,
                        matcher = MatchRule.Matcher.SUBSTRING,
                        pattern = pattern,
                        expectation = expectation,
                    ),
                ),
            combinator = MatchRule.Combinator.ALL,
            icon = icon,
        )

    @Test
    fun noRulesUsesFallbackIcon() {
        val resolved = NotificationIconResolver.resolveIcon(emptyList(), entry(), fallbackIcon = 5)

        assertEquals(5, resolved)
    }

    @Test
    fun satisfiedRuleWithoutIconUsesFallback() {
        val rules = listOf(rule(pattern = "Hello", icon = null))

        val resolved = NotificationIconResolver.resolveIcon(rules, entry(), fallbackIcon = 1)

        assertEquals(1, resolved)
    }

    @Test
    fun satisfiedRuleWithIconOverridesFallback() {
        val rules = listOf(rule(pattern = "Hello", icon = 8))

        val resolved = NotificationIconResolver.resolveIcon(rules, entry(), fallbackIcon = 1)

        assertEquals("LINE icon (8) must override the fallback", 8, resolved)
    }

    @Test
    fun unsatisfiedRuleWithIconKeepsFallback() {
        val rules = listOf(rule(pattern = "NOPE", icon = 4))

        val resolved = NotificationIconResolver.resolveIcon(rules, entry(), fallbackIcon = 2)

        assertEquals(2, resolved)
    }

    @Test
    fun firstSatisfiedRuleWithIconWinsInRuleOrder() {
        val first = rule(pattern = "Hello", icon = 3)
        val second = rule(pattern = "Hello", icon = 8)

        val resolved = NotificationIconResolver.resolveIcon(listOf(first, second), entry(), fallbackIcon = 1)

        assertEquals(3, resolved)
    }

    @Test
    fun laterIconRuleAppliesWhenEarlierSatisfiedRuleHasNoIcon() {
        val autoRule = rule(pattern = "Hello", icon = null)
        val iconRule = rule(pattern = "World", icon = 6)

        val resolved = NotificationIconResolver.resolveIcon(listOf(autoRule, iconRule), entry(), fallbackIcon = 0)

        assertEquals(6, resolved)
    }

    @Test
    fun mustNotMatchSatisfiedRuleAppliesItsIcon() {
        // Content "Hello World" does NOT contain "ABSENT" -> MUST_NOT_MATCH is satisfied
        val rules = listOf(rule(pattern = "ABSENT", icon = 7, expectation = MatchRule.Expectation.MUST_NOT_MATCH))

        val resolved = NotificationIconResolver.resolveIcon(rules, entry(), fallbackIcon = 1)

        assertEquals(7, resolved)
    }

    @Test
    fun iconOfUnsatisfiedFirstRuleIsSkippedForLaterRule() {
        val unsatisfied = rule(pattern = "NOPE", icon = 4)
        val satisfied = rule(pattern = "Hello", icon = 8)

        val resolved = NotificationIconResolver.resolveIcon(listOf(unsatisfied, satisfied), entry(), fallbackIcon = 1)

        assertEquals(8, resolved)
    }
}
