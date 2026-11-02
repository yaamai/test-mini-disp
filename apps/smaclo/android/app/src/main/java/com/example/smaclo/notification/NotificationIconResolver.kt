package com.example.smaclo.notification

/**
 * Resolves the display icon for an outgoing notification from the defined rules
 * (FR-010).
 *
 * Semantics:
 * - Rules are scanned in their stored order; the first rule that is SATISFIED
 *   (contracts C1) **and** declares an explicit [MatchRule.icon] wins.
 * - Rules without an icon override (auto) and unsatisfied rules are skipped.
 * - If no such rule exists the caller's [fallbackIcon] (package-mapped) is used.
 *
 * Pure and side-effect free: evaluation stays exactly [NotificationRuleEvaluator]'s
 * - the icon never influences matching.
 */
object NotificationIconResolver {
    /**
     * Pick the icon for a notification about to be transferred.
     *
     * @param rules Defined rules in stored order
     * @param entry The history entry being transferred (match subject)
     * @param fallbackIcon Icon used when no satisfied rule declares one
     * @return The icon (0-8) to put on the wire
     */
    fun resolveIcon(
        rules: List<MatchRule>,
        entry: NotificationHistoryEntry,
        fallbackIcon: Int,
    ): Int {
        val override =
            rules.firstOrNull { rule ->
                rule.icon != null &&
                    NotificationRuleEvaluator.evaluate(entry, rule) == RuleEvaluation.SATISFIED
            }
        return override?.icon ?: fallbackIcon
    }
}
