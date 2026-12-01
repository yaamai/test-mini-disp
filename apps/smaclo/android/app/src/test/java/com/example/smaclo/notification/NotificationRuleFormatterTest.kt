package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for FR-017 (message format templates).
 *
 * Contract (003 data-model.md): tokens {title}/{body}/{package}, regex capture
 * groups {1}..{9} (empty for non-REGEX or absent group), {{/}} escapes, unknown
 * {tokens} kept literally, output capped at 120 chars, resolveMessage picks the
 * first SATISFIED rule that declares a format, blank render -> null.
 */
class NotificationRuleFormatterTest {
    private val entry =
        NotificationHistoryEntry.create(
            title = "Order shipped",
            body = "Arrives tomorrow",
            sourcePackage = "com.example.shop",
            capturedAt = Instant.parse("2026-10-17T10:00:00Z"),
        )

    private fun rule(
        pattern: String = "shipped",
        matcher: MatchRule.Matcher = MatchRule.Matcher.SUBSTRING,
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
        target: MatchRule.Target = MatchRule.Target.CONTENT,
        format: String? = null,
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
            format = format,
        )

    @Test
    fun rendersTitleBodyPackagePlaceholders() {
        val rule = rule(format = "{title} | {body} | {package}")
        val rendered = NotificationRuleFormatter.render("{title} | {body} | {package}", entry, rule)

        assertEquals("Order shipped | Arrives tomorrow | com.example.shop", rendered)
    }

    @Test
    fun rendersRegexCaptureGroups() {
        val rule =
            rule(
                pattern = "Order (\\w+) (\\w+)",
                matcher = MatchRule.Matcher.REGEX,
                format = "{1}/{2}",
            )
        val rendered = NotificationRuleFormatter.render("{1}/{2}", entry, rule)

        assertEquals("shipped/Arrives", rendered)
    }

    @Test
    fun absentGroupRendersEmpty() {
        val rule =
            rule(pattern = "Order (\\w+)", matcher = MatchRule.Matcher.REGEX, format = "[{1}][{9}]")
        val rendered = NotificationRuleFormatter.render("[{1}][{9}]", entry, rule)

        assertEquals("[shipped][]", rendered)
    }

    @Test
    fun substringMatcherGroupsRenderEmpty() {
        val rule = rule(matcher = MatchRule.Matcher.SUBSTRING, format = "<{1}>")
        val rendered = NotificationRuleFormatter.render("<{1}>", entry, rule)

        assertEquals("<>", rendered)
    }

    @Test
    fun invalidRegexGroupsRenderEmpty() {
        val rule = rule(pattern = "[bad", matcher = MatchRule.Matcher.REGEX, format = "<{1}>")
        val rendered = NotificationRuleFormatter.render("<{1}>", entry, rule)

        assertEquals("<>", rendered)
    }

    @Test
    fun doubleBracesEscapeToLiterals() {
        val rule = rule(format = "{{{title}}}")
        val rendered = NotificationRuleFormatter.render("{{{title}}}", entry, rule)

        assertEquals("{Order shipped}", rendered)
    }

    @Test
    fun unknownTokenKeptLiterally() {
        val rule = rule(format = "a {foo} b {title}")
        val rendered = NotificationRuleFormatter.render("a {foo} b {title}", entry, rule)

        assertEquals("a {foo} b Order shipped", rendered)
    }

    @Test
    fun unmatchedBracesKeptLiterally() {
        val rule = rule(format = "{title")
        assertEquals("{title", NotificationRuleFormatter.render("{title", entry, rule))

        val rule2 = rule(format = "tail}")
        assertEquals("tail}", NotificationRuleFormatter.render("tail}", entry, rule2))
    }

    @Test
    fun outputCappedAt120Chars() {
        val format = "x".repeat(200)
        val rule = rule(format = format)
        val rendered = NotificationRuleFormatter.render(format, entry, rule)

        assertEquals(120, rendered.length)
    }

    @Test
    fun resolveMessagePicksFirstSatisfiedRuleWithFormat() {
        val rules =
            listOf(
                // satisfied, but declares no format
                rule(pattern = "Order"),
                rule(pattern = "shipped", format = "first:{title}"),
                rule(pattern = "Arrives", format = "second:{title}"),
            )
        assertEquals("first:Order shipped", NotificationRuleFormatter.resolveMessage(entry, rules))
    }

    @Test
    fun resolveMessageSkipsUnsatisfiedRuleWithFormat() {
        val rules =
            listOf(
                rule(pattern = "nope", format = "unsat"),
                rule(pattern = "shipped", format = "sat:{title}"),
            )
        assertEquals("sat:Order shipped", NotificationRuleFormatter.resolveMessage(entry, rules))
    }

    @Test
    fun resolveMessageNullWithoutSatisfiedFormatRule() {
        assertNull(NotificationRuleFormatter.resolveMessage(entry, emptyList()))
        assertNull(
            NotificationRuleFormatter.resolveMessage(entry, listOf(rule(pattern = "nope", format = "x"))),
        )
        assertNull(NotificationRuleFormatter.resolveMessage(entry, listOf(rule(pattern = "shipped"))))
    }

    @Test
    fun resolveMessageNullOnInvalidRegexRule() {
        val rules = listOf(rule(pattern = "[bad", matcher = MatchRule.Matcher.REGEX, format = "{title}"))
        assertNull(NotificationRuleFormatter.resolveMessage(entry, rules))
    }

    @Test
    fun resolveMessageNullOnBlankRender() {
        // A blank format cannot exist (MatchRule init), but a format that renders
        // to nothing (empty title token) must fall back to null as well.
        val emptyTitle =
            NotificationHistoryEntry.create(
                title = "",
                body = "Hi",
                sourcePackage = "com.example.shop",
                capturedAt = Instant.parse("2026-10-17T10:00:00Z"),
            )
        val rules = listOf(rule(pattern = "Hi", format = "{title}"))
        assertNull(NotificationRuleFormatter.resolveMessage(emptyTitle, rules))
    }
}
