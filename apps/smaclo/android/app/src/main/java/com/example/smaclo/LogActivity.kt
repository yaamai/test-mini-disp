package com.example.smaclo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.smaclo.databinding.ActivityLogBinding
import com.example.smaclo.log.DiagnosticsLog
import com.example.smaclo.workbench.WorkbenchActivity
import com.google.android.material.navigation.NavigationBarView
import kotlinx.coroutines.launch

/**
 * On-device diagnostic log view (FR-008, 003 FR-012).
 *
 * Renders the in-memory [DiagnosticsLog] ring buffer with auto-refresh on every
 * new entry, so BLE scan results, connection changes and payload hex dumps can be
 * validated on real hardware without adb. Tapping a line copies it to the clipboard.
 */
class LogActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLogBinding
    private lateinit var adapter: ArrayAdapter<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Bottom nav (003 FR-018): select this tab BEFORE listening so the
        // programmatic change does not re-open this screen.
        binding.bottomNav.root.selectedItemId = R.id.nav_logs
        binding.bottomNav.root.setOnItemSelectedListener(navListener)

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        binding.listLog.adapter = adapter

        binding.btnClearLog.setOnClickListener {
            DiagnosticsLog.clear()
        }

        binding.listLog.setOnItemClickListener { _, _, position, _ ->
            val line = adapter.getItem(position) ?: return@setOnItemClickListener
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.diagnostics_log_title), line))
            Toast.makeText(this, R.string.log_line_copied, Toast.LENGTH_SHORT).show()
        }

        observeLog()
    }

    override fun onResume() {
        super.onResume()
        // Returning via BACK from a tab leaves this screen's selection stale
        // (tabs open with REORDER_TO_FRONT); snap back without re-navigating
        // (004 FR-020).
        if (binding.bottomNav.root.selectedItemId != R.id.nav_logs) {
            binding.bottomNav.root.setOnItemSelectedListener(null)
            binding.bottomNav.root.selectedItemId = R.id.nav_logs
            binding.bottomNav.root.setOnItemSelectedListener(navListener)
        }
    }

    /** Bottom-nav tab selection (003 FR-018): other tabs open without duplicates. */
    private val navListener =
        NavigationBarView.OnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    openTab(MainActivity::class.java)
                    true
                }
                R.id.nav_notifications -> {
                    openTab(WorkbenchActivity::class.java)
                    true
                }
                R.id.nav_logs -> true
                else -> false
            }
        }

    /** Bring the target tab screen forward without stacking duplicates. */
    private fun openTab(target: Class<*>) {
        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun observeLog() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Render immediately, then refresh on every revision bump
                render()
                DiagnosticsLog.revision.collect {
                    render()
                }
            }
        }
    }

    private fun render() {
        val entries = DiagnosticsLog.snapshot()
        adapter.clear()
        adapter.addAll(entries)
        binding.tvLogCount.text = getString(R.string.log_entry_count, entries.size, DiagnosticsLog.MAX_ENTRIES)
    }
}
