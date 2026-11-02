package com.example.smaclo.notification

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/**
 * Gson persistence of match rules (003 FR-016, data-model.md).
 *
 * JSON object per rule with the fixed field set:
 * `{"id":"...","target":"CONTENT","matcher":"REGEX","pattern":"...","expectation":"MUST_MATCH","icon":null,"format":"..."}`
 *
 * Decoding goes through [RuleJson] (not reflection into [MatchRule]) so that
 * every rule is rebuilt via its constructor - validation in `init` runs, and
 * unknown/missing fields behave as documented: `icon`/`format` default to null,
 * unknown fields of a future version are ignored, anything invalid (corrupt
 * JSON, bad enum, bad UUID, invalid rule content) yields null so the store can
 * start empty instead of crashing.
 */
class RulePersistence(
    private val gson: Gson = Gson(),
) {
    /**
     * Serialize rules for SharedPreferences.
     *
     * @param rules Rules to store (session order)
     * @return JSON array string
     */
    fun toJson(rules: List<MatchRule>): String = gson.toJson(rules.map { RuleJson.from(it) })

    /**
     * Deserialize stored rules.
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
        val target: String? = null,
        val matcher: String? = null,
        val pattern: String? = null,
        val expectation: String? = null,
        val icon: Int? = null,
        val format: String? = null,
    ) {
        fun toRule(): MatchRule =
            MatchRule(
                id = UUID.fromString(checkNotNull(id)),
                target = MatchRule.Target.valueOf(checkNotNull(target)),
                matcher = MatchRule.Matcher.valueOf(checkNotNull(matcher)),
                pattern = checkNotNull(pattern),
                expectation = MatchRule.Expectation.valueOf(checkNotNull(expectation)),
                icon = icon,
                format = format,
            )

        companion object {
            fun from(rule: MatchRule): RuleJson =
                RuleJson(
                    id = rule.id.toString(),
                    target = rule.target.name,
                    matcher = rule.matcher.name,
                    pattern = rule.pattern,
                    expectation = rule.expectation.name,
                    icon = rule.icon,
                    format = rule.format,
                )
        }
    }
}
