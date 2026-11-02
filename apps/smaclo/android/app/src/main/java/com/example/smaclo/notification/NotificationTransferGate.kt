package com.example.smaclo.notification

/**
 * Rule-gated live transfer decision (003 FR-015, user decision: strict mode).
 *
 * Semantics (003 data-model.md):
 * - A captured notification leaves the phone only when at least one rule is
 *   SATISFIED (contracts C1) - zero rules means nothing is transferred.
 * - INVALID rules never count as satisfied (existing evaluator semantics).
 * - History capture happens before this gate and is never affected (C2).
 * - The workbench resend path does not consult the gate (explicit action).
 *
 * Pure and side-effect free.
 */
object NotificationTransferGate {
    /**
     * Whether [entry] may be transferred to the display under [rules].
     *
     * @param entry The captured notification being considered
     * @param rules Defined rules in stored order
     * @return true when at least one rule is satisfied
     */
    fun shouldTransfer(
        entry: NotificationHistoryEntry,
        rules: List<MatchRule>,
    ): Boolean = rules.any { NotificationRuleEvaluator.evaluate(entry, it) == RuleEvaluation.SATISFIED }
}
