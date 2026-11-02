package com.example.smaclo.workbench

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.example.smaclo.R
import com.example.smaclo.ble.NotificationIconMapper
import com.example.smaclo.databinding.ActivityRuleEditBinding
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.MatchRule
import com.example.smaclo.notification.NotificationRuleEvaluator
import com.example.smaclo.notification.NotificationRuleStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

/**
 * Rule create/edit screen implementing contracts C4 (FR-003/FR-004/FR-007).
 *
 * Full-screen Activity (post-validation feedback: a dialog was hard to use with the
 * soft keyboard). Create mode with optional FR-004 prefill, edit mode with id
 * preserved and delete confirmation. Live inline validation (empty/whitespace
 * pattern, pattern > 200 chars, syntactically invalid REGEX). Nothing is persisted
 * until save succeeds.
 */
class RuleEditActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRuleEditBinding
    private var existing: MatchRule? = null
    private var prefill: MatchRule? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRuleEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        existing = readRule(intent, EXTRA_EDIT)
        prefill = readRule(intent, EXTRA_PREFILL).takeIf { existing == null }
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
        initial?.let { applyRule(it) }

        binding.etPattern.addTextChangedListener(liveErrorWatcher)
        binding.etFormat.addTextChangedListener(liveErrorWatcher)
        binding.rgMatcher.setOnCheckedChangeListener { _, _ -> applyLiveError() }

        binding.btnRuleCancel.setOnClickListener { finish() }
        binding.btnRuleSave.setOnClickListener { save() }
        binding.btnRuleDelete.setOnClickListener { confirmDelete() }
    }

    /** Live inline validation for both pattern and format fields (contracts C4, 003 FR-017). */
    private val liveErrorWatcher =
        object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int,
            ) {
            }

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int,
            ) {
            }

            override fun afterTextChanged(s: Editable?) {
                applyLiveError()
                applyFormatLiveError()
            }
        }

    private fun applyRule(rule: MatchRule) {
        binding.rgTarget.check(
            when (rule.target) {
                MatchRule.Target.CONTENT -> R.id.rb_target_content
                MatchRule.Target.SOURCE_PACKAGE -> R.id.rb_target_package
            },
        )
        binding.rgMatcher.check(
            when (rule.matcher) {
                MatchRule.Matcher.SUBSTRING -> R.id.rb_matcher_substring
                MatchRule.Matcher.REGEX -> R.id.rb_matcher_regex
            },
        )
        binding.rgExpectation.check(
            when (rule.expectation) {
                MatchRule.Expectation.MUST_MATCH -> R.id.rb_expect_must_match
                MatchRule.Expectation.MUST_NOT_MATCH -> R.id.rb_expect_must_not
            },
        )
        binding.etPattern.setText(rule.pattern)
        binding.etPattern.setSelection(rule.pattern.length)
        // Spinner position 0 = auto (null); 1..8 select NotificationIconMapper.SENDABLE_ICONS
        binding.spIcon.setSelection(NotificationIconMapper.positionForIcon(rule.icon))
        binding.etFormat.setText(rule.format.orEmpty())
    }

    private fun save() {
        val pattern = binding.etPattern.text?.toString().orEmpty().trim()
        val errorRes = saveError(pattern)
        if (errorRes != null) {
            binding.tilPattern.error = getString(errorRes)
            return
        }
        binding.tilPattern.error = null

        val format = MatchRule.normalizeFormat(binding.etFormat.text?.toString())
        if (format != null && format.length > MatchRule.MAX_FORMAT_LENGTH) {
            binding.tilFormat.error = getString(R.string.workbench_rule_error_format_too_long)
            return
        }
        binding.tilFormat.error = null

        val current = existing
        val rule =
            MatchRule(
                id = current?.id ?: UUID.randomUUID(),
                target = readTarget(),
                matcher = readMatcher(),
                pattern = pattern,
                expectation = readExpectation(),
                icon = selectedIcon(),
                format = format,
            )
        if (current != null) {
            NotificationRuleStore.update(rule)
        } else {
            NotificationRuleStore.create(
                target = rule.target,
                matcher = rule.matcher,
                pattern = rule.pattern,
                expectation = rule.expectation,
                icon = rule.icon,
                format = rule.format,
            )
        }
        AppLogger.i(TAG, "Rule saved: ${rule.target}/${rule.matcher} '${rule.pattern}' format=${rule.format != null}")
        finish()
    }

    private fun confirmDelete() {
        val current = existing ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.workbench_rule_delete_confirm)
            .setPositiveButton(R.string.workbench_delete) { _, _ ->
                NotificationRuleStore.delete(current.id)
                AppLogger.i(TAG, "Rule deleted: '${current.pattern}'")
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyLiveError() {
        val raw = binding.etPattern.text?.toString().orEmpty()
        val trimmed = raw.trim()
        val errorRes =
            when {
                trimmed.isEmpty() -> null
                trimmed.length > MatchRule.MAX_PATTERN_LENGTH -> R.string.workbench_rule_error_too_long
                isRegex() && !NotificationRuleEvaluator.isValidPattern(trimmed) ->
                    R.string.workbench_rule_error_regex
                else -> null
            }
        binding.tilPattern.error = errorRes?.let { getString(it) }
    }

    /** Live format validation (003 FR-017): only the 200-char cap can fail. */
    private fun applyFormatLiveError() {
        val trimmed = binding.etFormat.text?.toString().orEmpty().trim()
        binding.tilFormat.error =
            if (trimmed.length > MatchRule.MAX_FORMAT_LENGTH) {
                getString(R.string.workbench_rule_error_format_too_long)
            } else {
                null
            }
    }

    private fun readTarget(): MatchRule.Target =
        when (binding.rgTarget.checkedRadioButtonId) {
            R.id.rb_target_package -> MatchRule.Target.SOURCE_PACKAGE
            else -> MatchRule.Target.CONTENT
        }

    private fun readMatcher(): MatchRule.Matcher =
        when (binding.rgMatcher.checkedRadioButtonId) {
            R.id.rb_matcher_regex -> MatchRule.Matcher.REGEX
            else -> MatchRule.Matcher.SUBSTRING
        }

    private fun readExpectation(): MatchRule.Expectation =
        when (binding.rgExpectation.checkedRadioButtonId) {
            R.id.rb_expect_must_not -> MatchRule.Expectation.MUST_NOT_MATCH
            else -> MatchRule.Expectation.MUST_MATCH
        }

    private fun isRegex(): Boolean = binding.rgMatcher.checkedRadioButtonId == R.id.rb_matcher_regex

    /** Spinner position 0 = auto (null); 1..8 = transmissible icon (FR-010). */
    private fun selectedIcon(): Int? = NotificationIconMapper.iconAtPosition(binding.spIcon.selectedItemPosition)

    @StringRes
    private fun saveError(pattern: String): Int? =
        when {
            pattern.isEmpty() -> R.string.workbench_rule_error_empty
            pattern.length > MatchRule.MAX_PATTERN_LENGTH -> R.string.workbench_rule_error_too_long
            isRegex() && !NotificationRuleEvaluator.isValidPattern(pattern) ->
                R.string.workbench_rule_error_regex
            else -> null
        }

    companion object {
        private const val TAG = "RuleEditActivity"
        private const val EXTRA_EDIT = "edit"
        private const val EXTRA_PREFILL = "prefill"
        private const val EXTRA_ID = "rule_id"
        private const val EXTRA_TARGET = "rule_target"
        private const val EXTRA_MATCHER = "rule_matcher"
        private const val EXTRA_PATTERN = "rule_pattern"
        private const val EXTRA_EXPECTATION = "rule_expectation"
        private const val EXTRA_ICON = "rule_icon"
        private const val EXTRA_FORMAT = "rule_format"

        /** Create mode, optionally prefilled from a history entry (FR-004). */
        fun newIntent(
            context: Context,
            prefill: MatchRule? = null,
        ): Intent = Intent(context, RuleEditActivity::class.java).apply { prefill?.let { putRule(EXTRA_PREFILL, it) } }

        /** Edit mode (id preserved, delete available). */
        fun editIntent(
            context: Context,
            rule: MatchRule,
        ): Intent = Intent(context, RuleEditActivity::class.java).apply { putRule(EXTRA_EDIT, rule) }

        private fun Intent.putRule(
            key: String,
            rule: MatchRule,
        ) {
            putExtra(key, true)
            putExtra(EXTRA_ID, rule.id.toString())
            putExtra(EXTRA_TARGET, rule.target.name)
            putExtra(EXTRA_MATCHER, rule.matcher.name)
            putExtra(EXTRA_PATTERN, rule.pattern)
            putExtra(EXTRA_EXPECTATION, rule.expectation.name)
            putExtra(EXTRA_ICON, rule.icon ?: -1)
            putExtra(EXTRA_FORMAT, rule.format.orEmpty())
        }

        private fun readRule(
            intent: Intent,
            flag: String,
        ): MatchRule? {
            if (!intent.getBooleanExtra(flag, false)) {
                return null
            }
            return runCatching {
                MatchRule(
                    id = UUID.fromString(intent.getStringExtra(EXTRA_ID)),
                    target = MatchRule.Target.valueOf(intent.getStringExtra(EXTRA_TARGET).orEmpty()),
                    matcher = MatchRule.Matcher.valueOf(intent.getStringExtra(EXTRA_MATCHER).orEmpty()),
                    pattern = intent.getStringExtra(EXTRA_PATTERN).orEmpty(),
                    expectation = MatchRule.Expectation.valueOf(intent.getStringExtra(EXTRA_EXPECTATION).orEmpty()),
                    icon = intent.getIntExtra(EXTRA_ICON, -1).takeIf { NotificationIconMapper.isValidIcon(it) },
                    format = intent.getStringExtra(EXTRA_FORMAT)?.takeIf { it.isNotEmpty() },
                )
            }.getOrNull()
        }
    }
}
