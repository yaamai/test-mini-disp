package com.example.smaclo.notification

/**
 * Capture-time package filter (007 FR-036).
 *
 * Pure and side-effect free: decides whether a notification from
 * [sourcePackage] may enter the capture pipeline (history + transfer) given
 * the persisted blocklist and its temporary enable flag. Exact,
 * case-sensitive package matching - no substring or wildcard semantics.
 */
object PackageFilter {
    /**
     * Whether a notification from [sourcePackage] should be captured.
     *
     * @param sourcePackage Source package of the posted notification
     * @param blocked Persisted blocklist (exact package names)
     * @param enabled Temporary filter switch; when false the blocklist is kept
     *   but nothing is excluded
     * @return true when the notification may be captured
     */
    fun shouldCapture(
        sourcePackage: String,
        blocked: Set<String>,
        enabled: Boolean,
    ): Boolean = !enabled || sourcePackage !in blocked
}
