package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Unit tests for FR-016 (rule persistence, Gson).
 *
 * Contract (003 data-model.md): JSON object per rule with the fixed field set,
 * icon/format missing -> Kotlin defaults (null), corrupt or invalid content ->
 * null (the store maps that to "start empty + log", never crashes).
 */
class RulePersistenceTest {
    private val persistence = RulePersistence()

    private fun rule(
        pattern: String = "hello",
        target: MatchRule.Target = MatchRule.Target.CONTENT,
        matcher: MatchRule.Matcher = MatchRule.Matcher.REGEX,
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
        icon: Int? = null,
        format: String? = null,
        id: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555"),
    ): MatchRule =
        MatchRule(
            id = id,
            target = target,
            matcher = matcher,
            pattern = pattern,
            expectation = expectation,
            icon = icon,
            format = format,
        )

    @Test
    fun roundTripPreservesAllFields() {
        val original =
            rule(
                pattern = "Order (\\d+)",
                target = MatchRule.Target.SOURCE_PACKAGE,
                matcher = MatchRule.Matcher.REGEX,
                expectation = MatchRule.Expectation.MUST_NOT_MATCH,
                icon = 4,
                format = "Shop {1}: {body}",
            )
        val decoded = persistence.fromJson(persistence.toJson(listOf(original)))

        assertEquals(listOf(original), decoded)
    }

    @Test
    fun roundTripKeepsNullIconAndFormat() {
        val original = rule(icon = null, format = null)
        val decoded = persistence.fromJson(persistence.toJson(listOf(original)))

        assertEquals(listOf(original), decoded)
    }

    @Test
    fun jsonUsesTheDocumentedFieldNames() {
        val json = persistence.toJson(listOf(rule(icon = 3, format = "{title}")))
        assertTrue(json.contains("\"target\":\"CONTENT\""))
        assertTrue(json.contains("\"matcher\":\"REGEX\""))
        assertTrue(json.contains("\"expectation\":\"MUST_MATCH\""))
        assertTrue(json.contains("\"icon\":3"))
        assertTrue(json.contains("\"format\":\"{title}\""))
        assertTrue(json.contains("\"pattern\":\"hello\""))
        assertTrue(json.contains("\"id\":\"11111111-2222-3333-4444-555555555555\""))
    }

    @Test
    fun emptyListRoundTrips() {
        val json = persistence.toJson(emptyList())
        assertEquals(emptyList<MatchRule>(), persistence.fromJson(json))
    }

    @Test
    fun missingIconAndFormatDefaultToNull() {
        val json =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"CONTENT\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"hi\"",
                expectation = "\"MUST_MATCH\"",
            )
        val decoded = persistence.fromJson(json)

        assertEquals(1, decoded?.size)
        assertNull(decoded?.single()?.icon)
        assertNull(decoded?.single()?.format)
    }

    @Test
    fun unknownFutureFieldsAreIgnored() {
        val json =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"CONTENT\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"hi\"",
                expectation = "\"MUST_MATCH\"",
                "futureField:42",
            )
        val decoded = persistence.fromJson(json)

        assertEquals(1, decoded?.size)
        assertEquals("hi", decoded?.single()?.pattern)
    }

    @Test
    fun corruptJsonReturnsNull() {
        assertNull(persistence.fromJson("not json at all"))
        assertNull(persistence.fromJson("{\"broken\":"))
        assertNull(persistence.fromJson("null"))
    }

    @Test
    fun invalidRuleContentReturnsNull() {
        val blankPattern =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"CONTENT\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"  \"",
                expectation = "\"MUST_MATCH\"",
            )
        assertNull(persistence.fromJson(blankPattern))

        val badEnum =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"NOPE\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"x\"",
                expectation = "\"MUST_MATCH\"",
            )
        assertNull(persistence.fromJson(badEnum))

        val badId =
            oneRuleJson(
                id = "\"not-a-uuid\"",
                target = "\"CONTENT\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"x\"",
                expectation = "\"MUST_MATCH\"",
            )
        assertNull(persistence.fromJson(badId))
    }

    @Test
    fun invalidIconValueReturnsNull() {
        val iconOne =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"CONTENT\"",
                matcher = "\"SUBSTRING\"",
                pattern = "\"x\"",
                expectation = "\"MUST_MATCH\"",
                "icon:1",
            )
        assertNull(persistence.fromJson(iconOne))
    }

    /** Build `[{...}]` from pre-quoted `key:value` fragments. */
    private fun oneRuleJson(
        id: String,
        target: String,
        matcher: String,
        pattern: String,
        expectation: String,
        vararg extra: String,
    ): String {
        val fields =
            buildList {
                add("id:$id")
                add("target:$target")
                add("matcher:$matcher")
                add("pattern:$pattern")
                add("expectation:$expectation")
                addAll(extra)
            }
        return fields.joinToString(separator = ",", prefix = "[{", postfix = "}]")
    }
}
