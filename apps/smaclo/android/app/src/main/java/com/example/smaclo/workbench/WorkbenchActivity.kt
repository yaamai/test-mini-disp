package com.example.smaclo.workbench

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.smaclo.LogActivity
import com.example.smaclo.MainActivity
import com.example.smaclo.R
import com.example.smaclo.ble.NotificationIconMapper
import com.example.smaclo.data.AppSettings
import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.databinding.ActivityWorkbenchBinding
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.MatchRule
import com.example.smaclo.notification.NotificationHistoryEntry
import com.example.smaclo.notification.NotificationHistoryStore
import com.example.smaclo.notification.NotificationIconResolver
import com.example.smaclo.notification.NotificationRuleEvaluator
import com.example.smaclo.notification.NotificationRuleFormatter
import com.example.smaclo.notification.NotificationRuleStore
import com.example.smaclo.notification.RuleEvaluation
import com.example.smaclo.service.TransferBus
import com.google.android.material.navigation.NavigationBarView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/** One history row with its derived (never stored) per-rule results and resend state. */
private data class WorkbenchRow(
    val entry: NotificationHistoryEntry,
    val badges: List<String>,
    val matched: Boolean,
    val resendState: ResendState?,
)

/** Per-rule transient resend state (data-model.md state machine; absent = IDLE). */
private sealed interface ResendState {
    data object Sending : ResendState

    data object Success : ResendState

    data class Failed(val reason: String, val isNotConnected: Boolean) : ResendState
}

/** Condition-target label for the rules list and debug screen (007 FR-034). */
private fun targetLabel(
    context: Context,
    target: MatchRule.Target,
): String =
    context.getString(
        when (target) {
            MatchRule.Target.CONTENT -> R.string.workbench_rule_target_content
            MatchRule.Target.SOURCE_PACKAGE -> R.string.workbench_rule_target_package
            MatchRule.Target.TITLE -> R.string.workbench_rule_target_title
            MatchRule.Target.BODY -> R.string.workbench_rule_target_body
        },
    )

/**
 * Notification test workbench (002).
 *
 * Lists the session notification history captured by [SmacloNotificationListenerService]
 * (contracts C2/C5), shows the notification-access guidance state (FR-009) and the
 * empty state, manages rules (US2) and - from US3 - resends matched entries. History
 * and rules are session-scoped in memory; capture and rule evaluation work without a
 * BLE connection (FR-008).
 */
class WorkbenchActivity : AppCompatActivity() {
    private lateinit var binding: ActivityWorkbenchBinding
    private lateinit var adapter: WorkbenchAdapter
    private lateinit var ruleAdapter: RuleAdapter
    private var latestEntries: List<NotificationHistoryEntry> = emptyList()
    private var latestRules: List<MatchRule> = emptyList()
    private var latestResendStates: Map<UUID, ResendState> = emptyMap()
    private val resendStates = MutableStateFlow<Map<UUID, ResendState>>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWorkbenchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Bottom nav (003 FR-018): select this tab BEFORE listening so the
        // programmatic change does not re-open this screen.
        binding.bottomNav.root.selectedItemId = R.id.nav_notifications
        binding.bottomNav.root.setOnItemSelectedListener(navListener)

        adapter =
            WorkbenchAdapter(
                onRowMenu = { entry, anchor -> showRowMenu(entry, anchor) },
                onResend = { entry -> resend(entry) },
            )
        binding.listWorkbench.layoutManager = LinearLayoutManager(this)
        binding.listWorkbench.adapter = adapter

        ruleAdapter =
            RuleAdapter(
                onEdit = { rule -> startActivity(RuleEditActivity.editIntent(this, rule)) },
                onDelete = { rule -> NotificationRuleStore.delete(rule.id) },
            )

        binding.btnGrantAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        binding.btnRules.visibility = View.VISIBLE
        binding.btnRules.setOnClickListener { showRules() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    NotificationHistoryStore.entries,
                    NotificationRuleStore.rules,
                    resendStates,
                ) { entries, rules, states -> Triple(entries, rules, states) }
                    .collect { (entries, rules, states) ->
                        latestEntries = entries
                        latestRules = rules
                        latestResendStates = states
                        render()
                    }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Returning via BACK from a tab leaves this screen's selection stale
        // (tabs open with REORDER_TO_FRONT); snap back without re-navigating
        // (004 FR-020).
        if (binding.bottomNav.root.selectedItemId != R.id.nav_notifications) {
            binding.bottomNav.root.setOnItemSelectedListener(null)
            binding.bottomNav.root.selectedItemId = R.id.nav_notifications
            binding.bottomNav.root.setOnItemSelectedListener(navListener)
        }
        // Notification access may have been granted/revoked in system settings.
        render()
    }

    /** Bottom-nav tab selection (003 FR-018): other tabs open without duplicates. */
    private val navListener =
        NavigationBarView.OnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    openTab(MainActivity::class.java)
                    true
                }
                R.id.nav_notifications -> true
                R.id.nav_logs -> {
                    openTab(LogActivity::class.java)
                    true
                }
                else -> false
            }
        }

    /** Bring the target tab screen forward without stacking duplicates. */
    private fun openTab(target: Class<*>) {
        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    /**
     * Render the C5 screen states and rederive all row badges/matched flags
     * (derived in-process, so rule changes reflect immediately - SC-002).
     */
    private fun render() {
        val access = hasNotificationAccess()
        binding.layoutAccessGuidance.visibility = if (access) View.GONE else View.VISIBLE
        binding.listWorkbench.visibility = if (access) View.VISIBLE else View.GONE
        binding.tvWorkbenchEmpty.visibility =
            if (access && latestEntries.isEmpty()) View.VISIBLE else View.GONE
        adapter.submit(latestEntries.map { entry -> buildRow(entry) })
        ruleAdapter.submit(latestRules)
    }

    private fun buildRow(entry: NotificationHistoryEntry): WorkbenchRow {
        val evaluations = latestRules.map { it to NotificationRuleEvaluator.evaluate(entry, it) }
        val badges = evaluations.map { (rule, result) -> "${badgeMark(result)} ${rule.shortLabel()}" }
        val matched = evaluations.any { (_, result) -> result == RuleEvaluation.SATISFIED }
        return WorkbenchRow(
            entry = entry,
            badges = badges,
            matched = matched,
            resendState = latestResendStates[entry.id],
        )
    }

    /** Compact row badge mark (007 FR-035): ✓ / ✗ / ! instead of raw enum names. */
    private fun badgeMark(result: RuleEvaluation): String =
        when (result) {
            RuleEvaluation.SATISFIED -> "✓"
            RuleEvaluation.NOT_SATISFIED -> "✗"
            RuleEvaluation.INVALID -> "!"
        }

    /**
     * Resend a matched entry through the no-queue transfer variant (contracts C3):
     * fast-path "display not connected" failure, otherwise [NotificationTransferService.transferNow]
     * on [Dispatchers.IO] with the outcome reflected on the row within 10 s (SC-003).
     * Never mutates history and never queues.
     */
    private fun resend(entry: NotificationHistoryEntry) {
        val transport = TransferBus.transport
        if (transport == null || !transport.isConnected) {
            AppLogger.i(TAG, "Resend rejected: display not connected (title='${entry.title}')")
            setResendState(
                entry.id,
                ResendState.Failed(reason = "display not connected", isNotConnected = true),
            )
            return
        }

        AppLogger.i(TAG, "Resend started: title='${entry.title}' package=${entry.sourcePackage}")
        setResendState(entry.id, ResendState.Sending)
        lifecycleScope.launch {
            // FR-010: rule icon override wins over the package-mapped icon
            val icon =
                NotificationIconResolver.resolveIcon(
                    rules = latestRules,
                    entry = entry,
                    fallbackIcon = NotificationIconMapper.mapPackageToIcon(entry.sourcePackage),
                )
            // 003 FR-017: same message format as the live path (gate-exempt resend)
            val customMessage = NotificationRuleFormatter.resolveMessage(entry, latestRules)
            val summary =
                NotificationSummary.create(
                    title = entry.title,
                    body = entry.body,
                    timestamp = entry.capturedAt,
                    priority = NotificationSummary.Priority.MEDIUM,
                    sourcePackage = entry.sourcePackage,
                    icon = icon,
                    customMessage = customMessage,
                )
            val success =
                withContext(Dispatchers.IO) {
                    TransferBus.transfer.transferNow(summary, transport)
                }
            val state =
                if (success) {
                    ResendState.Success
                } else {
                    ResendState.Failed(
                        reason = TransferBus.transfer.lastError.value ?: "transfer failed",
                        isNotConnected = false,
                    )
                }
            setResendState(entry.id, state)
            AppLogger.i(
                TAG,
                "Resend ${if (success) "succeeded" else "failed"}: title='${entry.title}'",
            )
        }
    }

    private fun setResendState(
        id: UUID,
        state: ResendState,
    ) {
        resendStates.value = resendStates.value + (id to state)
    }

    private fun hasNotificationAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    /** Rules list dialog: list/edit/delete plus "Add rule" (contracts C4). */
    private fun showRules() {
        val rules = NotificationRuleStore.rules.value
        val view: View =
            if (rules.isEmpty()) {
                TextView(this).apply {
                    text = getString(R.string.workbench_empty_rules)
                    setPadding(64, 48, 64, 48)
                }
            } else {
                RecyclerView(this).apply {
                    layoutManager = LinearLayoutManager(this@WorkbenchActivity)
                    adapter = ruleAdapter
                }
            }
        AlertDialog.Builder(this)
            .setTitle(R.string.workbench_rules)
            .setView(view)
            .setPositiveButton(R.string.workbench_add_rule) { _, _ ->
                startActivity(RuleEditActivity.newIntent(this))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Open the rule editor Activity for create (prefill null) or edit mode. */
    private fun openRuleEditor(prefill: MatchRule?) {
        startActivity(RuleEditActivity.newIntent(this, prefill))
    }

    /** FR-004 row menu: prefill a new rule, explain this entry's match, block its package. */
    private fun showRowMenu(
        entry: NotificationHistoryEntry,
        anchor: View,
    ) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(GROUP_PREFILL, MENU_FROM_CONTENT, 0, getString(R.string.workbench_prefill_content))
        popup.menu.add(GROUP_PREFILL, MENU_FROM_PACKAGE, 1, getString(R.string.workbench_prefill_package))
        popup.menu.add(GROUP_PREFILL, MENU_EXPLAIN, 2, getString(R.string.workbench_explain_match))
        popup.menu.add(GROUP_PREFILL, MENU_BLOCK_PACKAGE, 3, getString(R.string.workbench_block_package))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_FROM_CONTENT -> openRuleEditor(NotificationRuleStore.ruleFromContent(entry))
                MENU_FROM_PACKAGE -> openRuleEditor(NotificationRuleStore.ruleFromPackage(entry))
                MENU_EXPLAIN -> startActivity(RuleDebugActivity.intent(this, entry))
                MENU_BLOCK_PACKAGE -> blockPackage(entry.sourcePackage)
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    /**
     * 007 FR-036 quick action: add the package to the blocklist and make sure
     * the filter is active (toast confirms; the stored list persists).
     */
    private fun blockPackage(sourcePackage: String) {
        val settings = AppSettings(this)
        settings.blockedPackages = settings.blockedPackages + sourcePackage
        settings.blockedPackagesFilterEnabled = true
        AppLogger.i(TAG, "Package blocked: $sourcePackage")
        Toast.makeText(
            this,
            getString(R.string.workbench_package_blocked, sourcePackage),
            Toast.LENGTH_SHORT,
        ).show()
    }

    /** List adapter over history rows, newest first (contracts C2/C3). */
    private class WorkbenchAdapter(
        private val onRowMenu: (NotificationHistoryEntry, View) -> Unit,
        private val onResend: (NotificationHistoryEntry) -> Unit,
    ) : RecyclerView.Adapter<WorkbenchAdapter.RowVH>() {
        private var rows: List<WorkbenchRow> = emptyList()

        fun submit(next: List<WorkbenchRow>) {
            rows = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): RowVH {
            val view =
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_workbench_notification, parent, false)
            return RowVH(view)
        }

        override fun onBindViewHolder(
            holder: RowVH,
            position: Int,
        ) {
            holder.bind(rows[position])
        }

        inner class RowVH(view: View) : RecyclerView.ViewHolder(view) {
            private val tvTime: TextView = view.findViewById(R.id.tv_row_time)
            private val tvPackage: TextView = view.findViewById(R.id.tv_row_package)
            private val tvTitle: TextView = view.findViewById(R.id.tv_row_title)
            private val tvBody: TextView = view.findViewById(R.id.tv_row_body)
            private val tvBadges: TextView = view.findViewById(R.id.tv_row_badges)
            private val tvMatched: TextView = view.findViewById(R.id.tv_row_matched)
            private val btnRule: View = view.findViewById(R.id.btn_row_rule)
            private val tvOutcome: TextView = view.findViewById(R.id.tv_resend_outcome)
            private val btnResend: View = view.findViewById(R.id.btn_resend)

            fun bind(row: WorkbenchRow) {
                val context = itemView.context
                tvTime.text =
                    TIME_FORMAT.format(row.entry.capturedAt.atZone(ZoneId.systemDefault()))
                tvPackage.text = row.entry.sourcePackage
                tvTitle.text = row.entry.title
                tvBody.text = row.entry.body
                tvBadges.visibility = if (row.badges.isEmpty()) View.GONE else View.VISIBLE
                tvBadges.text = row.badges.joinToString("  ·  ")
                tvMatched.visibility = if (row.matched) View.VISIBLE else View.GONE

                val sending = row.resendState is ResendState.Sending
                btnResend.isEnabled = !sending
                btnResend.visibility = if (row.matched) View.VISIBLE else View.GONE
                val outcome =
                    when (val state = row.resendState) {
                        null -> null
                        ResendState.Sending -> context.getString(R.string.workbench_resend_sending)
                        ResendState.Success -> context.getString(R.string.workbench_resend_success)
                        is ResendState.Failed ->
                            if (state.isNotConnected) {
                                context.getString(R.string.workbench_resend_not_connected)
                            } else {
                                context.getString(R.string.workbench_resend_failed, state.reason)
                            }
                    }
                tvOutcome.visibility =
                    if (row.matched && outcome != null) View.VISIBLE else View.GONE
                tvOutcome.text = outcome.orEmpty()

                itemView.setOnLongClickListener { v ->
                    onRowMenu(row.entry, v)
                    true
                }
                btnRule.setOnClickListener { onRowMenu(row.entry, it) }
                btnResend.setOnClickListener { onResend(row.entry) }
            }
        }

        companion object {
            private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        }
    }

    /** Rules list adapter: summary, invalid flag, edit/delete actions (contracts C4). */
    private class RuleAdapter(
        private val onEdit: (MatchRule) -> Unit,
        private val onDelete: (MatchRule) -> Unit,
    ) : RecyclerView.Adapter<RuleAdapter.RuleVH>() {
        private var items: List<MatchRule> = emptyList()

        fun submit(next: List<MatchRule>) {
            items = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): RuleVH {
            val view =
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_workbench_rule, parent, false)
            return RuleVH(view)
        }

        override fun onBindViewHolder(
            holder: RuleVH,
            position: Int,
        ) {
            holder.bind(items[position])
        }

        inner class RuleVH(view: View) : RecyclerView.ViewHolder(view) {
            private val tvSummary: TextView = view.findViewById(R.id.tv_rule_summary)
            private val tvInvalid: TextView = view.findViewById(R.id.tv_rule_invalid)
            private val btnEdit: View = view.findViewById(R.id.btn_rule_edit)
            private val btnDelete: View = view.findViewById(R.id.btn_rule_delete)

            fun bind(rule: MatchRule) {
                val context = itemView.context
                val separator = if (rule.combinator == MatchRule.Combinator.ALL) " AND " else " OR "
                val summary =
                    rule.conditions.joinToString(separator) { cond ->
                        "${targetLabel(context, cond.target)}: ${cond.pattern}"
                    }
                tvSummary.text = summary
                val invalidRule =
                    rule.conditions.any {
                        it.matcher == MatchRule.Matcher.REGEX &&
                            !NotificationRuleEvaluator.isValidPattern(it.pattern)
                    }
                tvInvalid.visibility = if (invalidRule) View.VISIBLE else View.GONE
                btnEdit.setOnClickListener { onEdit(rule) }
                btnDelete.setOnClickListener { onDelete(rule) }
            }
        }
    }

    companion object {
        private const val TAG = "WorkbenchActivity"
        private const val GROUP_PREFILL = 1
        private const val MENU_FROM_CONTENT = 101
        private const val MENU_FROM_PACKAGE = 102
        private const val MENU_EXPLAIN = 103
        private const val MENU_BLOCK_PACKAGE = 104
    }
}
