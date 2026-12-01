package com.example.smaclo.workbench

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.smaclo.R
import com.example.smaclo.databinding.ActivityRuleDebugBinding
import com.example.smaclo.notification.MatchRule
import com.example.smaclo.notification.NotificationHistoryEntry
import com.example.smaclo.notification.NotificationHistoryStore
import com.example.smaclo.notification.NotificationRuleEvaluator
import com.example.smaclo.notification.NotificationRuleStore
import com.example.smaclo.notification.NotificationTransferGate
import com.example.smaclo.notification.RuleCondition
import com.example.smaclo.notification.RuleEvaluation
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Match-debug screen (007 FR-035): explains WHY one history entry passed or
 * failed every rule - per condition mark with the actual compared value, the
 * rule verdict, and the final transfer-gate decision. Opened from the
 * history-row long-press menu ("Explain match").
 */
class RuleDebugActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRuleDebugBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRuleDebugBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val entry = readEntry()
        if (entry == null) {
            finish()
            return
        }
        render(entry)
    }

    private fun readEntry(): NotificationHistoryEntry? {
        val raw = intent.getStringExtra(EXTRA_ENTRY_ID) ?: return null
        val id = runCatching { UUID.fromString(raw) }.getOrNull() ?: return null
        return NotificationHistoryStore.entries.value.firstOrNull { it.id == id }
    }

    private fun render(entry: NotificationHistoryEntry) {
        binding.tvDebugTime.text = TIME_FORMAT.format(entry.capturedAt.atZone(ZoneId.systemDefault()))
        binding.tvDebugPackage.text = entry.sourcePackage
        binding.tvDebugEntryTitle.text = entry.title
        binding.tvDebugEntryBody.text = entry.body

        val rules = NotificationRuleStore.rules.value
        val transfer = NotificationTransferGate.shouldTransfer(entry, rules)
        binding.tvDebugGate.text =
            getString(if (transfer) R.string.rule_debug_gate_yes else R.string.rule_debug_gate_no)
        binding.tvDebugGate.setTextColor(getColor(gateColor(transfer)))

        if (rules.isEmpty()) {
            binding.tvDebugNoRules.visibility = TextView.VISIBLE
            return
        }
        rules.forEachIndexed { index, rule ->
            binding.llDebugRules.addView(renderRule(entry, rule, index + 1))
        }
    }

    private fun renderRule(
        entry: NotificationHistoryEntry,
        rule: MatchRule,
        number: Int,
    ): LinearLayout {
        val view = LayoutInflater.from(this).inflate(R.layout.item_rule_debug, binding.llDebugRules, false)
        val combinatorLabel =
            getString(
                when (rule.combinator) {
                    MatchRule.Combinator.ALL -> R.string.workbench_rule_combinator_all
                    MatchRule.Combinator.ANY -> R.string.workbench_rule_combinator_any
                },
            )
        view.findViewById<TextView>(R.id.tv_rule_header).text =
            getString(R.string.rule_debug_rule_header, number, combinatorLabel)

        val container = view.findViewById<LinearLayout>(R.id.ll_rule_conditions)
        rule.conditions.forEach { condition ->
            val result = NotificationRuleEvaluator.evaluateCondition(entry, condition)
            val line = TextView(this)
            line.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            line.text = "${mark(result)} ${conditionDescription(condition)}"
            container.addView(line)

            val valueLine = TextView(this)
            valueLine.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            valueLine.text = getString(R.string.rule_debug_value, valueFor(entry, condition.target).take(VALUE_MAX))
            valueLine.setTextColor(getColor(R.color.smaclo_status_disconnected))
            val indent = (VALUE_INDENT_DP * resources.displayMetrics.density).toInt()
            valueLine.setPadding(indent, 0, 0, 0)
            container.addView(valueLine)
        }

        val verdict = NotificationRuleEvaluator.evaluate(entry, rule)
        val verdictText =
            when (verdict) {
                RuleEvaluation.SATISFIED -> getString(R.string.rule_debug_verdict_match)
                RuleEvaluation.NOT_SATISFIED -> getString(R.string.rule_debug_verdict_no_match)
                RuleEvaluation.INVALID -> getString(R.string.rule_debug_verdict_invalid)
            }
        val verdictView = view.findViewById<TextView>(R.id.tv_rule_verdict)
        verdictView.text = "${mark(verdict)} $verdictText"
        verdictView.setTextColor(getColor(verdictColor(verdict)))
        return view as LinearLayout
    }

    /** "Title does not contain \"Ad\"" style one-line description (007 FR-035). */
    private fun conditionDescription(condition: RuleCondition): String {
        val targetLabel =
            getString(
                when (condition.target) {
                    MatchRule.Target.CONTENT -> R.string.workbench_rule_target_content
                    MatchRule.Target.SOURCE_PACKAGE -> R.string.workbench_rule_target_package
                    MatchRule.Target.TITLE -> R.string.workbench_rule_target_title
                    MatchRule.Target.BODY -> R.string.workbench_rule_target_body
                },
            )
        val phraseRes =
            when {
                condition.matcher == MatchRule.Matcher.REGEX &&
                    condition.expectation == MatchRule.Expectation.MUST_MATCH -> R.string.rule_debug_regex
                condition.matcher == MatchRule.Matcher.REGEX -> R.string.rule_debug_not_regex
                condition.expectation == MatchRule.Expectation.MUST_MATCH -> R.string.rule_debug_contains
                else -> R.string.rule_debug_not_contains
            }
        return getString(R.string.rule_debug_cond_desc, targetLabel, getString(phraseRes), condition.pattern)
    }

    private fun mark(result: RuleEvaluation): String =
        when (result) {
            RuleEvaluation.SATISFIED -> PASS_MARK
            RuleEvaluation.NOT_SATISFIED -> FAIL_MARK
            RuleEvaluation.INVALID -> INVALID_MARK
        }

    private fun gateColor(transfer: Boolean): Int {
        return if (transfer) R.color.smaclo_status_connected else R.color.smaclo_status_error
    }

    private fun verdictColor(verdict: RuleEvaluation): Int =
        when (verdict) {
            RuleEvaluation.SATISFIED -> R.color.smaclo_status_connected
            RuleEvaluation.NOT_SATISFIED -> R.color.smaclo_status_error
            RuleEvaluation.INVALID -> R.color.smaclo_status_error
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

    companion object {
        private const val EXTRA_ENTRY_ID = "entry_id"
        private const val PASS_MARK = "✓"
        private const val FAIL_MARK = "✗"
        private const val INVALID_MARK = "!"
        private const val VALUE_MAX = 80
        private const val VALUE_INDENT_DP = 16
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

        /** Debug screen for one history entry (007 FR-035). */
        fun intent(
            context: Context,
            entry: NotificationHistoryEntry,
        ): Intent = Intent(context, RuleDebugActivity::class.java).putExtra(EXTRA_ENTRY_ID, entry.id.toString())
    }
}
