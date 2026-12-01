package com.example.smaclo.notification

import android.content.Context
import android.content.SharedPreferences
import com.example.smaclo.log.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Rule store: in-memory StateFlow with optional persistence (FR-003/FR-004,
 * research R2, contracts C4/C6, 003 FR-016).
 *
 * Before [attach] (unit tests, Application not yet created) the store is purely
 * in-memory and unchanged. After `attach(context)` the store is seeded from
 * SharedPreferences JSON and every mutation writes through. CRUD emits a fresh
 * list on [rules]. The two prefill helpers build candidates that are NOT stored
 * until the user confirms.
 */
object NotificationRuleStore {
    private const val TAG = "NotificationRuleStore"
    private const val PREFS_NAME = "smaclo_rules"
    private const val KEY_RULES = "rules_json"

    private val lock = Any()
    private val persistence = RulePersistence()

    private val _rules = MutableStateFlow<List<MatchRule>>(emptyList())

    /** Backing SharedPreferences once attached; null = unattached (in-memory only). */
    private var prefs: SharedPreferences? = null

    /** Defined rules of this session. */
    val rules: StateFlow<List<MatchRule>> = _rules.asStateFlow()

    /**
     * Attach the persisted store (003 FR-016): seed [rules] from storage once.
     * Corrupt content logs and starts empty - never crashes. No-op when already
     * attached (idempotent for tests and process restarts).
     */
    fun attach(context: Context) {
        synchronized(lock) {
            if (prefs != null) {
                return
            }
            val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = stored
            val json = stored.getString(KEY_RULES, null) ?: return
            val decoded = persistence.fromJson(json)
            if (decoded == null) {
                AppLogger.e(TAG, "Corrupt rule storage, starting with no rules")
                _rules.value = emptyList()
            } else {
                _rules.value = decoded
                AppLogger.i(TAG, "Loaded ${decoded.size} rule(s) from storage")
            }
        }
    }

    /**
     * Create a rule from its condition list (007 FR-034). Every condition's
     * pattern is trimmed first and must then be non-empty and at most
     * [MatchRule.MAX_PATTERN_LENGTH] chars; at least one condition is required
     * and the format is trimmed with blank stored as null (validation in the
     * [RuleCondition]/[MatchRule] init blocks).
     */
    fun create(
        conditions: List<RuleCondition>,
        combinator: MatchRule.Combinator,
        icon: Int? = null,
        format: String? = null,
    ): MatchRule {
        val rule =
            MatchRule(
                id = UUID.randomUUID(),
                conditions = conditions.map { it.copy(pattern = it.pattern.trim()) },
                combinator = combinator,
                icon = icon,
                format = MatchRule.normalizeFormat(format),
            )
        synchronized(lock) {
            _rules.value = _rules.value + rule
            persistLocked()
        }
        return rule
    }

    /**
     * Replace an existing rule with the same id (id preserved on edit, contracts C4).
     */
    fun update(rule: MatchRule): MatchRule {
        synchronized(lock) {
            val current = _rules.value
            val index = current.indexOfFirst { it.id == rule.id }
            require(index >= 0) { "Unknown rule id ${rule.id}" }
            val next = current.toMutableList()
            next[index] = rule
            _rules.value = next
            persistLocked()
        }
        return rule
    }

    /**
     * Delete a rule by id; its evaluations disappear from all rows immediately.
     */
    fun delete(id: UUID) {
        synchronized(lock) {
            _rules.value = _rules.value.filterNot { it.id == id }
            persistLocked()
        }
    }

    /**
     * Prefill candidate from an entry's content (FR-004 "from content"):
     * `CONTENT` + `SUBSTRING` + content pattern, default `MUST_MATCH`. Not stored.
     */
    fun ruleFromContent(entry: NotificationHistoryEntry): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            conditions =
                listOf(
                    RuleCondition(
                        target = MatchRule.Target.CONTENT,
                        matcher = MatchRule.Matcher.SUBSTRING,
                        pattern = entry.content.trim().take(MatchRule.MAX_PATTERN_LENGTH),
                        expectation = MatchRule.Expectation.MUST_MATCH,
                    ),
                ),
            combinator = MatchRule.Combinator.ALL,
        )

    /**
     * Prefill candidate from an entry's source package (FR-004 "from package"):
     * `SOURCE_PACKAGE` + `SUBSTRING` + package pattern, default `MUST_MATCH`. Not stored.
     */
    fun ruleFromPackage(entry: NotificationHistoryEntry): MatchRule =
        MatchRule(
            id = UUID.randomUUID(),
            conditions =
                listOf(
                    RuleCondition(
                        target = MatchRule.Target.SOURCE_PACKAGE,
                        matcher = MatchRule.Matcher.SUBSTRING,
                        pattern = entry.sourcePackage,
                        expectation = MatchRule.Expectation.MUST_MATCH,
                    ),
                ),
            combinator = MatchRule.Combinator.ALL,
        )

    /**
     * Clear all rules (app restart equivalent; used by tests). When attached,
     * also wipes the stored JSON (003 data-model).
     */
    fun clear() {
        synchronized(lock) {
            _rules.value = emptyList()
            prefs?.edit()?.remove(KEY_RULES)?.apply()
        }
    }

    /** Write the current rules through to storage (call with [lock] held). */
    private fun persistLocked() {
        val target = prefs ?: return
        target.edit().putString(KEY_RULES, persistence.toJson(_rules.value)).apply()
    }
}
