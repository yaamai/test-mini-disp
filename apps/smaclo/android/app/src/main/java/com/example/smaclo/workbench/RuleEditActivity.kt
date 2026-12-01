package com.example.smaclo.workbench

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.smaclo.R
import com.example.smaclo.ble.NotificationIconMapper
import com.example.smaclo.databinding.ActivityRuleEditBinding
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.MatchRule
import com.example.smaclo.notification.NotificationRuleEvaluator
import com.example.smaclo.notification.NotificationRuleStore
import com.example.smaclo.notification.RuleCondition
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.UUID

/**
 * Rule create/edit screen implementing contracts C4 (FR-003/FR-004/FR-007),
 * amended by 007 FR-034: a rule is a list of condition rows joined by the
 * ALL/ANY combinator.
 *
 * Condition rows are inflated dynamically ([R.layout.item_rule_condition]);
 * at least one row always exists. Each row carries the same validation as
 * pre-007 (empty/blank pattern, > 200 chars, syntactically invalid REGEX).
 * Edit mode passes the rule **id** (store lookup); the FR-004 prefill extras
 * still deliver a single-condition rule. Nothing is persisted until save.
 */
class RuleEditActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRuleEditBinding
    private var existing: MatchRule? = null
    private var prefill: MatchRule? = null

    /** One dynamic condition row and its views. */
    private class ConditionRow(val root: View) {
        val label: TextView = root.findViewById(R.id.tv_condition_label)
        val btnRemove: View = root.findViewById(R.id.btn_remove_condition)
        val spTarget: Spinner = root.findViewById(R.id.sp_condition_target)
        val rgMatcher: android.widget.RadioGroup = root.findViewById(R.id.rg_condition_matcher)
        val tilPattern: TextInputLayout = root.findViewById(R.id.til_condition_pattern)
        val etPattern: TextInputEditText = root.findViewById(R.id.et_condition_pattern)
        val rgExpectation: android.widget.RadioGroup = root.findViewById(R.id.rg_condition_expectation)
    }

    private val rows = mutableListOf<ConditionRow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRuleEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        existing = readExistingRule()
        prefill = readPrefillRule().takeIf { existing == null }
        val initial = existing ?: prefill

        binding.tvEditTitle.setText(
            if (existing != null) R.string.workbench_rule_edit_title else R.string.workbench_rule_create_title,
        )
        if (existing != null) {
            binding.btnRuleDelete.visibility = View.VISIBLE
        }
        binding.spIcon.adapter =
            ArrayAdapter.createFromResource(
                this,
                R.array.workbench_rule_icon_choices,
                android.R.layout.simple_spinner_item,
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        binding.btnAddCondition.setOnClickListener { addConditionRow(null) }
        binding.etFormat.addTextChangedListener(formatWatcher)
        initial?.let { applyRule(it) } ?: addConditionRow(null)

        binding.btnRuleCancel.setOnClickListener { finish() }
        binding.btnRuleSave.setOnClickListener { save() }
        binding.btnRuleDelete.setOnClickListener { confirmDelete() }
    }

    /** Edit mode: resolve the rule by id from the store (007 C4 amendment). */
    private fun readExistingRule(): MatchRule? {
        val raw = intent.getStringExtra(EXTRA_EDIT) ?: return null
        val id = runCatching { UUID.fromString(raw) }.getOrNull() ?: return null
        return NotificationRuleStore.rules.value.firstOrNull { it.id == id }
    }

    /** Prefill mode (FR-004): the legacy extras form one ALL rule. */
    private fun readPrefillRule(): MatchRule? {
        if (!intent.getBooleanExtra(EXTRA_PREFILL, false)) {
            return null
        }
        return runCatching {
            MatchRule(
                id = UUID.fromString(intent.getStringExtra(EXTRA_ID)),
                conditions =
                    listOf(
                        RuleCondition(
                            target = MatchRule.Target.valueOf(intent.getStringExtra(EXTRA_TARGET).orEmpty()),
                            matcher = MatchRule.Matcher.valueOf(intent.getStringExtra(EXTRA_MATCHER).orEmpty()),
                            pattern = intent.getStringExtra(EXTRA_PATTERN).orEmpty(),
                            expectation = MatchRule.Expectation.valueOf(intent.getStringExtra(EXTRA_EXPECTATION).orEmpty()),
                        ),
                    ),
                combinator = MatchRule.Combinator.ALL,
            )
        }.getOrNull()
    }

    private fun applyRule(rule: MatchRule) {
        binding.rgCombinator.check(
            when (rule.combinator) {
                MatchRule.Combinator.ALL -> R.id.rb_combinator_all
                MatchRule.Combinator.ANY -> R.id.rb_combinator_any
            },
        )
        // Spinner position 0 = auto (null); 1..8 select NotificationIconMapper.SENDABLE_ICONS
        binding.spIcon.setSelection(NotificationIconMapper.positionForIcon(rule.icon))
        binding.etFormat.setText(rule.format.orEmpty())
        rule.conditions.forEach { addConditionRow(it) }
    }

    /**
     * Inflate one condition row, prefill it (or use defaults) and wire its
     * live validation and remove action.
     */
    private fun addConditionRow(condition: RuleCondition?) {
        val row = ConditionRow(LayoutInflater.from(this).inflate(R.layout.item_rule_condition, binding.llConditions, false))
        row.spTarget.adapter =
            ArrayAdapter.createFromResource(
                this,
                R.array.workbench_rule_target_choices,
                android.R.layout.simple_spinner_item,
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        val cond = condition
        row.spTarget.setSelection(
            when (cond?.target) {
                MatchRule.Target.TITLE -> 1
                MatchRule.Target.BODY -> 2
                MatchRule.Target.SOURCE_PACKAGE -> 3
                else -> 0
            },
        )
        row.rgMatcher.check(
            if (cond?.matcher == MatchRule.Matcher.REGEX) R.id.rb_matcher_regex else R.id.rb_matcher_substring,
        )
        row.rgExpectation.check(
            if (cond?.expectation == MatchRule.Expectation.MUST_NOT_MATCH) {
                R.id.rb_expect_must_not
            } else {
                R.id.rb_expect_must_match
            },
        )
        row.etPattern.setText(cond?.pattern.orEmpty())

        val watcher =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) = Unit

                override fun afterTextChanged(s: Editable?) {
                    applyRowLiveError(row)
                }
            }
        row.etPattern.addTextChangedListener(watcher)
        row.rgMatcher.setOnCheckedChangeListener { _, _ -> applyRowLiveError(row) }
        row.btnRemove.setOnClickListener { removeConditionRow(row) }

        binding.llConditions.addView(row.root)
        rows += row
        renumberRows()
    }

    /** Remove a row (never below one) and renumber the survivors. */
    private fun removeConditionRow(row: ConditionRow) {
        if (rows.size <= 1) {
            return
        }
        binding.llConditions.removeView(row.root)
        rows.remove(row)
        renumberRows()
    }

    /** Show "Condition N" labels and the remove buttons only when removable. */
    private fun renumberRows() {
        rows.forEachIndexed { index, row ->
            row.label.text = getString(R.string.workbench_rule_condition_label, index + 1)
            row.btnRemove.visibility = if (rows.size > 1) View.VISIBLE else View.GONE
        }
    }

    /** Live inline validation of one pattern field (contracts C4). */
    private fun applyRowLiveError(row: ConditionRow) {
        val trimmed = row.etPattern.text?.toString().orEmpty().trim()
        val isRegex = row.rgMatcher.checkedRadioButtonId == R.id.rb_matcher_regex
        val errorRes =
            when {
                trimmed.isEmpty() -> null
                trimmed.length > MatchRule.MAX_PATTERN_LENGTH -> R.string.workbench_rule_error_too_long
                isRegex && !NotificationRuleEvaluator.isValidPattern(trimmed) -> R.string.workbench_rule_error_regex
                else -> null
            }
        row.tilPattern.error = errorRes?.let { getString(it) }
    }

    /** Live format validation (003 FR-017): only the 200-char cap can fail. */
    private val formatWatcher =
        object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int,
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int,
            ) = Unit

            override fun afterTextChanged(s: Editable?) {
                val trimmed = binding.etFormat.text?.toString().orEmpty().trim()
                binding.tilFormat.error =
                    if (trimmed.length > MatchRule.MAX_FORMAT_LENGTH) {
                        getString(R.string.workbench_rule_error_format_too_long)
                    } else {
                        null
                    }
            }
        }

    /**
     * Read and validate all rows. Returns null after flagging the first
     * invalid row (inline error) - never throws for user input.
     */
    private fun readConditions(): List<RuleCondition>? {
        val collected = mutableListOf<RuleCondition>()
        var firstBad: ConditionRow? = null
        rows.forEach { row ->
            val pattern = row.etPattern.text?.toString().orEmpty().trim()
            val isRegex = row.rgMatcher.checkedRadioButtonId == R.id.rb_matcher_regex
            val errorRes =
                when {
                    pattern.isEmpty() -> R.string.workbench_rule_error_empty
                    pattern.length > MatchRule.MAX_PATTERN_LENGTH -> R.string.workbench_rule_error_too_long
                    isRegex && !NotificationRuleEvaluator.isValidPattern(pattern) -> R.string.workbench_rule_error_regex
                    else -> null
                }
            if (errorRes != null) {
                row.tilPattern.error = getString(errorRes)
                if (firstBad == null) {
                    firstBad = row
                }
            } else {
                row.tilPattern.error = null
                collected +=
                    RuleCondition(
                        target =
                            when (row.spTarget.selectedItemPosition) {
                                1 -> MatchRule.Target.TITLE
                                2 -> MatchRule.Target.BODY
                                3 -> MatchRule.Target.SOURCE_PACKAGE
                                else -> MatchRule.Target.CONTENT
                            },
                        matcher =
                            if (isRegex) {
                                MatchRule.Matcher.REGEX
                            } else {
                                MatchRule.Matcher.SUBSTRING
                            },
                        pattern = pattern,
                        expectation =
                            if (row.rgExpectation.checkedRadioButtonId == R.id.rb_expect_must_not) {
                                MatchRule.Expectation.MUST_NOT_MATCH
                            } else {
                                MatchRule.Expectation.MUST_MATCH
                            },
                    )
            }
        }
        if (firstBad != null) {
            firstBad?.root?.requestFocus()
            return null
        }
        if (collected.isEmpty()) {
            return null
        }
        return collected
    }

    private fun readCombinator(): MatchRule.Combinator =
        if (binding.rgCombinator.checkedRadioButtonId == R.id.rb_combinator_any) {
            MatchRule.Combinator.ANY
        } else {
            MatchRule.Combinator.ALL
        }

    private fun save() {
        val conditions = readConditions() ?: return

        val format = MatchRule.normalizeFormat(binding.etFormat.text?.toString())
        if (format != null && format.length > MatchRule.MAX_FORMAT_LENGTH) {
            binding.tilFormat.error = getString(R.string.workbench_rule_error_format_too_long)
            return
        }
        binding.tilFormat.error = null

        val current = existing
        val icon = selectedIcon()
        val combinator = readCombinator()
        if (current != null) {
            NotificationRuleStore.update(
                MatchRule(
                    id = current.id,
                    conditions = conditions,
                    combinator = combinator,
                    icon = icon,
                    format = format,
                ),
            )
        } else {
            NotificationRuleStore.create(
                conditions = conditions,
                combinator = combinator,
                icon = icon,
                format = format,
            )
        }
        AppLogger.i(
            TAG,
            "Rule saved: ${conditions.size} condition(s), $combinator, format=${format != null}",
        )
        finish()
    }

    private fun confirmDelete() {
        val current = existing ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.workbench_rule_delete_confirm)
            .setPositiveButton(R.string.workbench_delete) { _, _ ->
                NotificationRuleStore.delete(current.id)
                AppLogger.i(TAG, "Rule deleted: id=${current.id}")
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Spinner position 0 = auto (null); 1..8 = transmissible icon (FR-010). */
    private fun selectedIcon(): Int? = NotificationIconMapper.iconAtPosition(binding.spIcon.selectedItemPosition)

    companion object {
        private const val TAG = "RuleEditActivity"
        private const val EXTRA_PREFILL = "prefill"
        private const val EXTRA_ID = "rule_id"
        private const val EXTRA_TARGET = "rule_target"
        private const val EXTRA_MATCHER = "rule_matcher"
        private const val EXTRA_PATTERN = "rule_pattern"
        private const val EXTRA_EXPECTATION = "rule_expectation"

        /** Create mode, optionally prefilled from a history entry (FR-004). */
        fun newIntent(
            context: Context,
            prefill: MatchRule? = null,
        ): Intent = Intent(context, RuleEditActivity::class.java).apply { prefill?.let { putRule(it) } }

        /** Edit mode: id-carrying intent (resolved against the store). */
        fun editIntent(
            context: Context,
            rule: MatchRule,
        ): Intent = Intent(context, RuleEditActivity::class.java).apply { putExtra(EXTRA_EDIT, rule.id.toString()) }

        private const val EXTRA_EDIT = "edit"

        /** Prefill serialization: the single pre-filled condition only (FR-004). */
        private fun Intent.putRule(rule: MatchRule) {
            putExtra(EXTRA_PREFILL, true)
            putExtra(EXTRA_ID, rule.id.toString())
            val first = rule.conditions.first()
            putExtra(EXTRA_TARGET, first.target.name)
            putExtra(EXTRA_MATCHER, first.matcher.name)
            putExtra(EXTRA_PATTERN, first.pattern)
            putExtra(EXTRA_EXPECTATION, first.expectation.name)
        }
    }
}
