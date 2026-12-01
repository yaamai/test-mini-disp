package com.example.smaclo.notification

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/**
 * Gson persistence of match rules (003 FR-016, amended 007 FR-034).
 *
 * New wire shape (007 data-model.md), JSON object per rule:
 * `{"id":"...","conditions":[{"target":"...","matcher":"...","pattern":"...",`
 * `"expectation":"..."}],"combinator":"ALL","icon":null,"format":"..."}`
 *
 * Legacy (pre-007) single-condition objects - top-level `target`/`matcher`/
 * `pattern`/`expectation` - still decode: they are wrapped into a
 * one-condition `ALL` rule. When both shapes are present, `conditions` wins.
 *
 * Decoding goes through [RuleJson] (not reflection into [MatchRule]) so that
 * every rule is rebuilt via its constructor - validation in `init` runs, and
 * unknown/missing fields behave as documented: `icon`/`format` default to null,
 * unknown fields of a future version are ignored, anything invalid (corrupt
 * JSON, bad enum, bad UUID, empty conditions, invalid rule content) yields null
 * so the store can start empty instead of crashing.
 */
class RulePersistence(
    private val gson: Gson = Gson(),
) {
    /**
     * Serialize rules for SharedPreferences (always the 007 shape).
     *
     * @param rules Rules to store (session order)
     * @return JSON array string
     */
    fun toJson(rules: List<MatchRule>): String = gson.toJson(rules.map { RuleJson.from(it) })

    /**
     * Deserialize stored rules (007 shape or legacy pre-007 shape).
     *
     * @param json Stored JSON array string
     * @return The rules, or null when the content is corrupt or invalid
     */
    fun fromJson(json: String): List<MatchRule>? {
        return try {
            val type = object : TypeToken<List<RuleJson>>() {}.type
            val parsed: List<RuleJson>? = gson.fromJson(json, type)
            parsed?.map { it.toRule() }
        } catch (e: Exception) {
            null
        }
    }

    /** Wire shape of one rule; missing icon/format fall back to null. */
    private data class RuleJson(
        val id: String? = null,
        val conditions: List<ConditionJson>? = null,
        val combinator: String? = null,
        // Legacy (pre-007) single-condition fields
        val target: String? = null,
        val matcher: String? = null,
        val pattern: String? = null,
        val expectation: String? = null,
        val icon: Int? = null,
        val format: String? = null,
    ) {
        fun toRule(): MatchRule {
            val decoded =
                when {
                    !conditions.isNullOrEmpty() -> conditions.map { it.toCondition() }
                    else ->
                        listOf(
                            RuleCondition(
                                target = MatchRule.Target.valueOf(checkNotNull(target)),
                                matcher = MatchRule.Matcher.valueOf(checkNotNull(matcher)),
                                pattern = checkNotNull(pattern),
                                expectation = MatchRule.Expectation.valueOf(checkNotNull(expectation)),
                            ),
                        )
                }
            return MatchRule(
                id = UUID.fromString(checkNotNull(id)),
                conditions = decoded,
                combinator =
                    if (combinator == null) {
                        MatchRule.Combinator.ALL
                    } else {
                        MatchRule.Combinator.valueOf(combinator)
                    },
                icon = icon,
                format = format,
            )
        }

        companion object {
            fun from(rule: MatchRule): RuleJson =
                RuleJson(
                    id = rule.id.toString(),
                    conditions = rule.conditions.map { ConditionJson.from(it) },
                    combinator = rule.combinator.name,
                    icon = rule.icon,
                    format = rule.format,
                )
        }
    }

    /** Wire shape of one condition (007 shape only). */
    private data class ConditionJson(
        val target: String? = null,
        val matcher: String? = null,
        val pattern: String? = null,
        val expectation: String? = null,
    ) {
        fun toCondition(): RuleCondition =
            RuleCondition(
                target = MatchRule.Target.valueOf(checkNotNull(target)),
                matcher = MatchRule.Matcher.valueOf(checkNotNull(matcher)),
                pattern = checkNotNull(pattern),
                expectation = MatchRule.Expectation.valueOf(checkNotNull(expectation)),
            )

        companion object {
            fun from(condition: RuleCondition): ConditionJson =
                ConditionJson(
                    target = condition.target.name,
                    matcher = condition.matcher.name,
                    pattern = condition.pattern,
                    expectation = condition.expectation.name,
                )
        }
    }
}
