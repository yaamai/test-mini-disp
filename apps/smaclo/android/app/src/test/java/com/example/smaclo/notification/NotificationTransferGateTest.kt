package com.example.smaclo.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for FR-015 (rule-gated live transfer, user decision 1: strict mode).
 *
 * The gate decides whether a captured notification may leave the phone.
 * History capture itself is never gated (contracts C2, amended by 003).
 * INVALID regex rules never count as satisfied (contracts C1).
 */
class NotificationTransferGateTest {
    private fun entry(
        title: String = "Order shipped",
        body: String = "Your parcel is on the way",
        sourcePackage: String = "com.example.shop",
    ): NotificationHistoryEntry =
        NotificationHistoryEntry.create(
            title = title,
            body = body,
            sourcePackage = sourcePackage,
            capturedAt = Instant.parse("2026-10-17T10:00:00Z"),
        )

    private fun rule(
        pattern: String,
        matcher: MatchRule.Matcher = MatchRule.Matcher.SUBSTRING,
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
        target: MatchRule.Target = MatchRule.Target.CONTENT,
    ): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            conditions =
                listOf(
                    RuleCondition(
                        target = target,
                        matcher = matcher,
                        pattern = pattern,
                        expectation = expectation,
                    ),
                ),
            combinator = MatchRule.Combinator.ALL,
        )

    @Test
    fun zeroRulesNeverTransfer() {
        assertFalse(NotificationTransferGate.shouldTransfer(entry(), emptyList()))
    }

    @Test
    fun unsatisfiedRuleBlocksTransfer() {
        val rules = listOf(rule("missing-token"))
        assertFalse(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun invalidRegexRuleDoesNotCountAsSatisfied() {
        val rules = listOf(rule("[unclosed", matcher = MatchRule.Matcher.REGEX))
        assertFalse(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun anySatisfiedRuleTransfers() {
        val rules = listOf(rule("Order shipped"), rule("other"))
        assertTrue(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun satisfiedRuleAfterUnsatisfiedOneTransfers() {
        val rules = listOf(rule("nope"), rule("parcel"))
        assertTrue(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun satisfiedMustNotMatchRuleTransfers() {
        val rules = listOf(rule("never-there", expectation = MatchRule.Expectation.MUST_NOT_MATCH))
        assertTrue(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun packageTargetGateWorksIndependently() {
        val rules = listOf(rule("com.example.shop", target = MatchRule.Target.SOURCE_PACKAGE))
        assertTrue(NotificationTransferGate.shouldTransfer(entry(), rules))
    }

    @Test
    fun mixedValidAndInvalidRulesSatisfiedValidWins() {
        val rules = listOf(rule("[bad", matcher = MatchRule.Matcher.REGEX), rule("on the way"))
        assertTrue(NotificationTransferGate.shouldTransfer(entry(), rules))
    }
}
