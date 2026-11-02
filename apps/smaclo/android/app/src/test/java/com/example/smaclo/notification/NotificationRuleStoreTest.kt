package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant

/**
 * Unit tests for the session rule store (T013): CRUD on StateFlow, the two prefill
 * helpers of FR-004 (contracts C4), id preservation on edit, and pattern validation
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
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )

        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertEquals(created, NotificationRuleStore.rules.value[0])
        assertNotSame("Create must emit a fresh list instance", before, NotificationRuleStore.rules.value)
    }

    @Test
    fun updatePreservesIdAndEmitsNewList() {
        val created =
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        val beforeList = NotificationRuleStore.rules.value

        val updated =
            NotificationRuleStore.update(
                created.copy(expectation = MatchRule.Expectation.MUST_NOT_MATCH),
            )

        assertEquals("Id must be preserved on edit", created.id, updated.id)
        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertEquals(MatchRule.Expectation.MUST_NOT_MATCH, NotificationRuleStore.rules.value[0].expectation)
        assertNotSame(beforeList, NotificationRuleStore.rules.value)
    }

    @Test
    fun deleteRemovesOnlyTheRequestedRule() {
        val first =
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "one",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        NotificationRuleStore.create(
            target = MatchRule.Target.SOURCE_PACKAGE,
            matcher = MatchRule.Matcher.SUBSTRING,
            pattern = "com.example.app",
            expectation = MatchRule.Expectation.MUST_MATCH,
        )
        val beforeList = NotificationRuleStore.rules.value

        NotificationRuleStore.delete(first.id)

        assertEquals(1, NotificationRuleStore.rules.value.size)
        assertTrue(NotificationRuleStore.rules.value.none { it.id == first.id })
        assertNotSame(beforeList, NotificationRuleStore.rules.value)
    }

    @Test
    fun updateUnknownIdIsRejected() {
        assertThrows { NotificationRuleStore.update(entry().let { NotificationRuleStore.ruleFromContent(it).copy(pattern = "x") }) }
    }

    // --- Prefill helpers (FR-004 / C4) -------------------------------------

    @Test
    fun ruleFromContentPrefillsContentSubstringMustMatch() {
        val source = entry(title = "Hello", body = "World")

        val candidate = NotificationRuleStore.ruleFromContent(source)

        assertEquals(MatchRule.Target.CONTENT, candidate.target)
        assertEquals(MatchRule.Matcher.SUBSTRING, candidate.matcher)
        assertEquals("Hello World", candidate.pattern)
        assertEquals(MatchRule.Expectation.MUST_MATCH, candidate.expectation)
        assertTrue("Prefill must not save anything", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun ruleFromPackagePrefillsPackageSubstringMustMatch() {
        val source = entry(sourcePackage = "com.example.messaging")

        val candidate = NotificationRuleStore.ruleFromPackage(source)

        assertEquals(MatchRule.Target.SOURCE_PACKAGE, candidate.target)
        assertEquals(MatchRule.Matcher.SUBSTRING, candidate.matcher)
        assertEquals("com.example.messaging", candidate.pattern)
        assertEquals(MatchRule.Expectation.MUST_MATCH, candidate.expectation)
        assertTrue("Prefill must not save anything", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun ruleFromContentTruncatesOverlongContent() {
        val source = entry(title = "T".repeat(50), body = "B".repeat(200))

        val candidate = NotificationRuleStore.ruleFromContent(source)

        assertTrue(
            "Prefill pattern must respect the 200 char limit",
            candidate.pattern.length <= MatchRule.MAX_PATTERN_LENGTH,
        )
    }

    // --- Pattern validation (data-model.md) --------------------------------

    @Test
    fun createTrimsPattern() {
        val created =
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "   padded   ",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )

        assertEquals("padded", created.pattern)
        assertEquals("padded", NotificationRuleStore.rules.value[0].pattern)
    }

    @Test
    fun createRejectsEmptyAndBlankPatterns() {
        assertThrows {
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertThrows {
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "    ",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertTrue("Failed creates must not persist", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun createRejectsPatternLongerThan200Chars() {
        assertThrows {
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "x".repeat(MatchRule.MAX_PATTERN_LENGTH + 1),
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertTrue("Overlong create must not persist", NotificationRuleStore.rules.value.isEmpty())
    }

    @Test
    fun matchRuleInitRejectsUntrimmedOrBlankPattern() {
        assertThrows {
            MatchRule(
                id = java.util.UUID.randomUUID(),
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = " not trimmed ",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertThrows {
            MatchRule(
                id = java.util.UUID.randomUUID(),
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
        assertThrows {
            MatchRule(
                id = java.util.UUID.randomUUID(),
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "y".repeat(201),
                expectation = MatchRule.Expectation.MUST_MATCH,
            )
        }
    }

    // --- Send icon (FR-010) -----------------------------------------------

    @Test
    fun createStoresExplicitSendIcon() {
        val created =
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
                icon = 8,
            )

        assertEquals("LINE icon (8) must be stored", 8, created.icon)
        assertEquals(8, NotificationRuleStore.rules.value[0].icon)
    }

    @Test
    fun createDefaultsSendIconToAuto() {
        val created =
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )

        assertEquals(null, created.icon)
    }

    @Test
    fun createRejectsIconOutsideProtocolRange() {
        assertThrows {
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
                icon = 9,
            )
        }
    }

    @Test
    fun createRejectsInvalidIconOne() {
        // Icon 1 ("invalid") is rejected by the display - must never be selectable
        assertThrows {
            NotificationRuleStore.create(
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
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
                target = MatchRule.Target.CONTENT,
                matcher = MatchRule.Matcher.SUBSTRING,
                pattern = "SMACLO",
                expectation = MatchRule.Expectation.MUST_MATCH,
            )

        NotificationRuleStore.update(created.copy(icon = 3))

        assertEquals(3, NotificationRuleStore.rules.value.single().icon)
    }
}
