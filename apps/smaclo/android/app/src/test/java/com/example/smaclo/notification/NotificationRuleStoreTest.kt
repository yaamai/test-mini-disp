package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for the session rule store (T013, amended 007 FR-034): CRUD on
 * StateFlow with the condition-list model, the two prefill helpers of
 * FR-004 (contracts C4), id preservation on edit, and pattern validation
 * (trimmed, non-empty, max 200 chars - data-model.md).
 */
class NotificationRuleStoreTest {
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

    private fun condition(
        target: MatchRule.Target = MatchRule.Target.CONTENT,
        matcher: MatchRule.Matcher = MatchRule.Matcher.SUBSTRING,
        pattern: String = "SMACLO",
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
    ): RuleCondition =
        RuleCondition(
            target = target,
            matcher = matcher,
            pattern = pattern,
            expectation = expectation,
        )

    private fun assertThrows(block: () -> Any) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected: validation rules of data-model.md
        }
    }

    // --- CRUD --------------------------------------------------------------

    @Test
    fun createAppendsRuleAndEmitsNewList() {
        val before = NotificationRuleStore.rules.value

        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
            )

        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertEquals(created, NotificationRuleStore.rules.value[0])
        assertNotSame("Create must emit a fresh list instance", before, NotificationRuleStore.rules.value)
    }

    @Test
    fun updatePreservesIdAndEmitsNewList() {
        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
            )
        val beforeList = NotificationRuleStore.rules.value

        val updated =
            NotificationRuleStore.update(
                created.copy(combinator = MatchRule.Combinator.ANY),
            )

        assertEquals("Id must be preserved on edit", created.id, updated.id)
        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertEquals(MatchRule.Combinator.ANY, NotificationRuleStore.rules.value[0].combinator)
        assertNotSame(beforeList, NotificationRuleStore.rules.value)
    }

    @Test
    fun deleteRemovesOnlyTheRequestedRule() {
        val first =
            NotificationRuleStore.create(
                conditions = listOf(condition(pattern = "one")),
                combinator = MatchRule.Combinator.ALL,
            )
        NotificationRuleStore.create(
            conditions = listOf(condition(target = MatchRule.Target.SOURCE_PACKAGE, pattern = "com.example.app")),
            combinator = MatchRule.Combinator.ALL,
        )
        val beforeList = NotificationRuleStore.rules.value

        NotificationRuleStore.delete(first.id)

        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertTrue(NotificationRuleStore.rules.value.none { it.id == first.id })
        assertNotSame(beforeList, NotificationRuleStore.rules.value)
    }

    @Test
    fun updateUnknownIdIsRejected() {
        assertThrows { NotificationRuleStore.update(NotificationRuleStore.ruleFromContent(entry())) }
    }

    // --- Prefill helpers (FR-004 / C4) -------------------------------------

    @Test
    fun ruleFromContentPrefillsContentSubstringMustMatch() {
        val source = entry(title = "Hello", body = "World")

        val candidate = NotificationRuleStore.ruleFromContent(source)

        assertEquals(1, candidate.conditions.size)
        val cond = candidate.conditions.single()
        assertEquals(MatchRule.Target.CONTENT, cond.target)
        assertEquals(MatchRule.Matcher.SUBSTRING, cond.matcher)
        assertEquals("Hello World", cond.pattern)
        assertEquals(MatchRule.Expectation.MUST_MATCH, cond.expectation)
        assertEquals(MatchRule.Combinator.ALL, candidate.combinator)
        assertTrue("Prefill must not save anything", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun ruleFromPackagePrefillsPackageSubstringMustMatch() {
        val source = entry(sourcePackage = "com.example.messaging")

        val candidate = NotificationRuleStore.ruleFromPackage(source)

        assertEquals(1, candidate.conditions.size)
        val cond = candidate.conditions.single()
        assertEquals(MatchRule.Target.SOURCE_PACKAGE, cond.target)
        assertEquals(MatchRule.Matcher.SUBSTRING, cond.matcher)
        assertEquals("com.example.messaging", cond.pattern)
        assertEquals(MatchRule.Expectation.MUST_MATCH, cond.expectation)
        assertTrue("Prefill must not save anything", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun ruleFromContentTruncatesOverlongContent() {
        val source = entry(title = "T".repeat(50), body = "B".repeat(200))

        val candidate = NotificationRuleStore.ruleFromContent(source)

        assertTrue(
            "Prefill pattern must respect the 200 char limit",
            candidate.conditions.single().pattern.length <= MatchRule.MAX_PATTERN_LENGTH,
        )
    }

    // --- Pattern validation (data-model.md) --------------------------------

    @Test
    fun createTrimsPattern() {
        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition(pattern = "   padded   ")),
                combinator = MatchRule.Combinator.ALL,
            )

        assertEquals("padded", created.conditions.single().pattern)
        assertEquals("padded", NotificationRuleStore.rules.value[0].conditions.single().pattern)
    }

    @Test
    fun createRejectsEmptyAndBlankPatterns() {
        assertThrows {
            NotificationRuleStore.create(
                conditions = listOf(condition(pattern = "")),
                combinator = MatchRule.Combinator.ALL,
            )
        }
        assertThrows {
            NotificationRuleStore.create(
                conditions = listOf(condition(pattern = "    ")),
                combinator = MatchRule.Combinator.ALL,
            )
        }
        assertTrue("Failed creates must not persist", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun createRejectsPatternLongerThan200Chars() {
        assertThrows {
            NotificationRuleStore.create(
                conditions = listOf(condition(pattern = "x".repeat(MatchRule.MAX_PATTERN_LENGTH + 1))),
                combinator = MatchRule.Combinator.ALL,
            )
        }
        assertTrue("Overlong create must not persist", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun createRejectsEmptyConditionList() {
        assertThrows {
            NotificationRuleStore.create(
                conditions = emptyList(),
                combinator = MatchRule.Combinator.ALL,
            )
        }
        assertTrue(NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun ruleConditionInitRejectsBlankOrOverlongPattern() {
        assertThrows {
            RuleCondition(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertThrows {
            RuleCondition(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "y".repeat(201),
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
    }

    @Test
    fun matchRuleInitRejectsEmptyConditions() {
        assertThrows {
            MatchRule(
                id = UUID.randomUUID(),
                conditions = emptyList(),
                combinator = MatchRule.Combinator.ALL,
            )
        }
    }

    // --- Send icon (FR-010) -----------------------------------------------

    @Test
    fun createStoresExplicitSendIcon() {
        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
                icon = 8,
            )

        assertEquals("LINE icon (8) must be stored", 8, created.icon)
        assertEquals(8, NotificationRuleStore.rules.value[0].icon)
    }

    @Test
    fun createDefaultsSendIconToAuto() {
        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
            )

        assertEquals(null, created.icon)
    }

    @Test
    fun createRejectsIconOutsideProtocolRange() {
        assertThrows {
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
                icon = 9,
            )
        }
    }

    @Test
    fun createRejectsInvalidIconOne() {
        // Icon 1 ("invalid") is rejected by the display - must never be selectable
        assertThrows {
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
                icon = 1,
            )
        }
    }

    @Test
    fun prefillHelpersDefaultToAutoIcon() {
        assertEquals(null, NotificationRuleStore.ruleFromContent(entry()).icon)
        assertEquals(null, NotificationRuleStore.ruleFromPackage(entry()).icon)
    }

    @Test
    fun updatePersistsEditedIcon() {
        val created =
            NotificationRuleStore.create(
                conditions = listOf(condition()),
                combinator = MatchRule.Combinator.ALL,
            )

        NotificationRuleStore.update(created.copy(icon = 3))

        assertEquals(3, NotificationRuleStore.rules.value.single().icon)
    }
}
