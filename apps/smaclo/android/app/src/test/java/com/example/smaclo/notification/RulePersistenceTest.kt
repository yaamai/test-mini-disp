package com.example.smaclo.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Unit tests for rule persistence (003 FR-016, amended 007 FR-034).
 *
 * Contract (007 data-model.md): the new wire shape carries
 * `conditions` + `combinator`; legacy pre-007 JSON (single top-level
 * target/matcher/pattern/expectation) decodes as a one-condition ALL rule;
 * corrupt or invalid content -> null (the store starts empty, never
 * crashes).
 */
class RulePersistenceTest {
    private val persistence = RulePersistence()

    private fun condition(
        target: MatchRule.Target = MatchRule.Target.CONTENT,
        matcher: MatchRule.Matcher = MatchRule.Matcher.REGEX,
        pattern: String = "hello",
        expectation: MatchRule.Expectation = MatchRule.Expectation.MUST_MATCH,
    ): RuleCondition =
        RuleCondition(
            target = target,
            matcher = matcher,
            pattern = pattern,
            expectation = expectation,
        )

    private fun rule(
        conditions: List<RuleCondition> = listOf(condition()),
        combinator: MatchRule.Combinator = MatchRule.Combinator.ALL,
        icon: Int? = null,
        format: String? = null,
        id: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555"),
    ): MatchRule =
        MatchRule(
            id = id,
            conditions = conditions,
            combinator = combinator,
            icon = icon,
            format = format,
        )

    @Test
    fun roundTripPreservesAllFields() {
        val original =
            rule(
                conditions =
                    listOf(
                        condition(pattern = "Order (\\d+)"),
                        condition(
                            target = MatchRule.Target.TITLE,
                            matcher = MatchRule.Matcher.SUBSTRING,
                            pattern = "ship",
                            expectation = MatchRule.Expectation.MUST_NOT_MATCH,
                        ),
                    ),
                combinator = MatchRule.Combinator.ANY,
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

        assertTrue(json.contains("\"conditions\":["))
        assertTrue(json.contains("\"target\":\"CONTENT\""))
        assertTrue(json.contains("\"matcher\":\"REGEX\""))
        assertTrue(json.contains("\"expectation\":\"MUST_MATCH\""))
        assertTrue(json.contains("\"combinator\":\"ALL\""))
        assertTrue(json.contains("\"icon\":3"))
        assertTrue(json.contains("\"format\":\"{title}\""))
        assertTrue(json.contains("\"pattern\":\"hello\""))
        assertTrue(json.contains("\"id\":\"11111111-2222-3333-4444-555555555555\""))
    }

    @Test
    fun legacySingleConditionJsonDecodesAsAllRule() {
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
        val decodedRule = decoded?.single()
        assertEquals(MatchRule.Combinator.ALL, decodedRule?.combinator)
        assertEquals(1, decodedRule?.conditions?.size)
        assertEquals(MatchRule.Target.CONTENT, decodedRule?.conditions?.single()?.target)
        assertEquals(MatchRule.Matcher.SUBSTRING, decodedRule?.conditions?.single()?.matcher)
        assertEquals("hi", decodedRule?.conditions?.single()?.pattern)
        assertEquals(MatchRule.Expectation.MUST_MATCH, decodedRule?.conditions?.single()?.expectation)
    }

    @Test
    fun legacyJsonKeepsIconAndFormat() {
        val json =
            oneRuleJson(
                id = "\"11111111-2222-3333-4444-555555555555\"",
                target = "\"SOURCE_PACKAGE\"",
                matcher = "\"REGEX\"",
                pattern = "\"com.shop\"",
                expectation = "\"MUST_NOT_MATCH\"",
                "icon:5",
                "format:\"{title}\"",
            )
        val decoded = persistence.fromJson(json)

        assertEquals(5, decoded?.single()?.icon)
        assertEquals("{title}", decoded?.single()?.format)
        assertEquals(MatchRule.Expectation.MUST_NOT_MATCH, decoded?.single()?.conditions?.single()?.expectation)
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
        assertEquals("hi", decoded?.single()?.conditions?.single()?.pattern)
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
    fun emptyConditionsListReturnsNull() {
        val json =
            "[{\"id\":\"11111111-2222-3333-4444-555555555555\"," +
                "\"conditions\":[],\"combinator\":\"ALL\"}]"
        assertNull(persistence.fromJson(json))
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

    /** Build legacy `[{...}]` from pre-quoted `key:value` fragments. */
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
