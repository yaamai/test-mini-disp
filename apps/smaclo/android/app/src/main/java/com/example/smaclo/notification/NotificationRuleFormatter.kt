package com.example.smaclo.notification

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Message format templates for transferred notifications (003 FR-017).
 *
 * Semantics (003 data-model.md):
 * - Tokens: `{title}` / `{body}` / `{package}` from the entry; `{1}`..`{9}` are
 *   capture groups of the rule's first REGEX condition matched against that
 *   condition's target (empty string when the rule has no REGEX condition, the
 *   regex is invalid, no match happened, or the group does not exist).
 * - `{{` / `}}` render literal braces; any other unknown `{...}` is kept literally.
 * - The rendered output is capped at [MAX_RENDERED_LENGTH] chars.
 * - [resolveMessage] picks the first SATISFIED rule (contracts C1) that declares
 *   a format and returns its render; blank renders and "no such rule" yield null
 *   so the caller falls back to the default `title: body` message.
 *
 * Pure and side-effect free: evaluation stays exactly [NotificationRuleEvaluator]'s -
 * the format never influences matching.
 */
object NotificationRuleFormatter {
    /** Cap applied to every rendered message (003 assumption). */
    const val MAX_RENDERED_LENGTH = 120

    /**
     * Render a format template for one entry under its rule.
     *
     * @param format The rule's format template (validated, non-blank)
     * @param entry The history entry being transferred (match subject)
     * @param rule The rule whose pattern/target drive tokens and groups
     * @return The rendered message, at most [MAX_RENDERED_LENGTH] chars
     */
    fun render(
        format: String,
        entry: NotificationHistoryEntry,
        rule: MatchRule,
    ): String {
        // {1}..{9} groups come from the rule's first REGEX condition (007
        // data-model); a rule without a REGEX condition renders groups empty.
        val groupSource = rule.conditions.firstOrNull { it.matcher == MatchRule.Matcher.REGEX }
        val targetValue = groupSource?.let { valueFor(entry, it.target) }
        val groups = if (groupSource != null && targetValue != null) captureGroups(groupSource, targetValue) else null
        val out = StringBuilder()
        var i = 0
        while (i < format.length) {
            val c = format[i]
            when {
                c == '{' && i + 1 < format.length && format[i + 1] == '{' -> {
                    out.append('{')
                    i += 2
                }
                c == '}' && i + 1 < format.length && format[i + 1] == '}' -> {
                    out.append('}')
                    i += 2
                }
                c == '{' -> {
                    val close = format.indexOf('}', i + 1)
                    if (close == -1) {
                        out.append(format, i, format.length)
                        break
                    }
                    val token = format.substring(i + 1, close)
                    out.append(resolveToken(token, entry, groups))
                    i = close + 1
                }
                else -> {
                    out.append(c)
                    i += 1
                }
            }
        }
        return out.toString().take(MAX_RENDERED_LENGTH)
    }

    /**
     * Message for an outgoing notification under the defined rules.
     *
     * @param entry The history entry being transferred
     * @param rules Defined rules in stored order
     * @return The first satisfied rule's rendered format, or null (caller falls
     *   back to the default `title: body`)
     */
    fun resolveMessage(
        entry: NotificationHistoryEntry,
        rules: List<MatchRule>,
    ): String? {
        val rule =
            rules.firstOrNull {
                it.format != null &&
                    NotificationRuleEvaluator.evaluate(entry, it) == RuleEvaluation.SATISFIED
            }
                ?: return null
        val rendered = render(rule.format!!, entry, rule)
        return rendered.takeIf { it.isNotBlank() }
    }

    private fun resolveToken(
        token: String,
        entry: NotificationHistoryEntry,
        groups: List<String>?,
    ): String =
        when {
            token == "title" -> entry.title
            token == "body" -> entry.body
            token == "package" -> entry.sourcePackage
            token.length == 1 && token[0] in '1'..'9' ->
                groups?.getOrNull(token[0] - '1') ?: ""
            else -> "{$token}"
        }

    /** Capture groups of the condition's pattern on its target value; null when unavailable. */
    private fun captureGroups(
        condition: RuleCondition,
        targetValue: String,
    ): List<String>? {
        if (condition.matcher != MatchRule.Matcher.REGEX) {
            return null
        }
        return try {
            val matcher = Pattern.compile(condition.pattern).matcher(targetValue)
            if (!matcher.find()) {
                null
            } else {
                (1..matcher.groupCount()).map { matcher.group(it) ?: "" }
            }
        } catch (e: PatternSyntaxException) {
            null
        }
    }

    private fun valueFor(
        entry: NotificationHistoryEntry,
        target: MatchRule.Target,
    ): String =
        when (target) {
            MatchRule.Target.CONTENT -> entry.content
            MatchRule.Target.SOURCE_PACKAGE -> entry.sourcePackage
            MatchRule.Target.TITLE -> entry.title
            MatchRule.Target.BODY -> entry.body
        }
}
