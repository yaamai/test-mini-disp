package com.example.smaclo.settings

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.smaclo.R
import com.example.smaclo.data.AppSettings
import com.example.smaclo.databinding.ActivitySettingsBinding
import com.example.smaclo.log.AppLogger
import com.example.smaclo.schedule.SyncIntervalOptions
import com.example.smaclo.schedule.SyncScheduler
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Sync-interval settings screen (005 FR-030; flexible presets + custom
 * values since 006 FR-032/FR-033).
 *
 * Each spinner lists the [SyncIntervalOptions] presets plus a trailing
 * `Custom…` entry (and a leading `Custom (N …)` row while the stored value
 * is not a preset). A changed selection is persisted to [AppSettings] and
 * the matching alarm is rescheduled immediately.
 */
class SettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var appSettings: AppSettings
    private lateinit var scheduler: SyncScheduler
    private var suppressTimeSelection = false
    private var suppressWeatherSelection = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        appSettings = AppSettings(this)
        scheduler = SyncScheduler(this)

        setupTimeSyncSpinner()
        setupWeatherIntervalSpinner()
    }

    private fun setupTimeSyncSpinner() {
        binding.spinnerTimeInterval.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    if (suppressTimeSelection) {
                        return
                    }
                    if (position == binding.spinnerTimeInterval.count - 1) {
                        showTimeCustomDialog()
                        return
                    }
                    val minutes = SyncIntervalOptions.TIME_SYNC_PRESETS[position]
                    if (minutes == appSettings.timeSyncIntervalMinutes) {
                        return
                    }
                    appSettings.timeSyncIntervalMinutes = minutes
                    scheduler.scheduleTimeSync()
                    AppLogger.i(TAG, "Time sync interval updated: ${timeLabel(minutes)}")
                    showToast(getString(R.string.settings_time_interval_updated, timeLabel(minutes)))
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        renderTimeSpinner(appSettings.timeSyncIntervalMinutes)
    }

    private fun setupWeatherIntervalSpinner() {
        binding.spinnerWeatherInterval.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    if (suppressWeatherSelection) {
                        return
                    }
                    if (position == binding.spinnerWeatherInterval.count - 1) {
                        showWeatherCustomDialog()
                        return
                    }
                    val hours = SyncIntervalOptions.WEATHER_UPDATE_PRESETS[position]
                    if (hours == appSettings.weatherUpdateIntervalHours) {
                        return
                    }
                    appSettings.weatherUpdateIntervalHours = hours
                    scheduler.scheduleWeatherUpdate()
                    AppLogger.i(TAG, "Weather update interval updated: ${weatherLabel(hours)}")
                    showToast(getString(R.string.settings_weather_interval_updated, weatherLabel(hours)))
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        renderWeatherSpinner(appSettings.weatherUpdateIntervalHours)
    }

    private fun renderTimeSpinner(current: Int) {
        val presetIndex = SyncIntervalOptions.timeSyncIndex(current)
        val items =
            spinnerItems(
                currentLabel = getString(R.string.settings_custom_time_display, current),
                presetIndex = presetIndex,
                presetLabels = SyncIntervalOptions.TIME_SYNC_PRESETS.map { timeLabel(it) },
            )
        val selection = if (presetIndex >= 0) presetIndex else 0
        suppressTimeSelection = true
        binding.spinnerTimeInterval.adapter = spinnerAdapter(items)
        binding.spinnerTimeInterval.setSelection(selection)
        binding.spinnerTimeInterval.post { suppressTimeSelection = false }
    }

    private fun renderWeatherSpinner(current: Int) {
        val presetIndex = SyncIntervalOptions.weatherUpdateIndex(current)
        val items =
            spinnerItems(
                currentLabel = getString(R.string.settings_custom_weather_display, current),
                presetIndex = presetIndex,
                presetLabels = SyncIntervalOptions.WEATHER_UPDATE_PRESETS.map { weatherLabel(it) },
            )
        val selection = if (presetIndex >= 0) presetIndex else 0
        suppressWeatherSelection = true
        binding.spinnerWeatherInterval.adapter = spinnerAdapter(items)
        binding.spinnerWeatherInterval.setSelection(selection)
        binding.spinnerWeatherInterval.post { suppressWeatherSelection = false }
    }

    private fun spinnerItems(
        currentLabel: String,
        presetIndex: Int,
        presetLabels: List<String>,
    ): List<String> {
        val custom = getString(R.string.settings_custom_option)
        return if (presetIndex >= 0) {
            presetLabels + custom
        } else {
            listOf(currentLabel) + presetLabels + custom
        }
    }

    private fun spinnerAdapter(items: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_item, items).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

    private fun showTimeCustomDialog() {
        showCustomIntervalDialog(
            title = R.string.settings_time_interval_label,
            range = R.string.settings_custom_range_time,
            current = appSettings.timeSyncIntervalMinutes,
            min = SyncIntervalOptions.TIME_SYNC_MIN_MINUTES,
            max = SyncIntervalOptions.TIME_SYNC_MAX_MINUTES,
            onValue = { value ->
                val minutes = SyncIntervalOptions.clampTimeSyncMinutes(value)
                appSettings.timeSyncIntervalMinutes = minutes
                scheduler.scheduleTimeSync()
                AppLogger.i(TAG, "Time sync interval updated: ${timeLabel(minutes)}")
                showToast(getString(R.string.settings_time_interval_updated, timeLabel(minutes)))
                renderTimeSpinner(minutes)
            },
        )
    }

    private fun showWeatherCustomDialog() {
        showCustomIntervalDialog(
            title = R.string.settings_weather_interval_label,
            range = R.string.settings_custom_range_weather,
            current = appSettings.weatherUpdateIntervalHours,
            min = SyncIntervalOptions.WEATHER_UPDATE_MIN_HOURS,
            max = SyncIntervalOptions.WEATHER_UPDATE_MAX_HOURS,
            onValue = { value ->
                val hours = SyncIntervalOptions.clampWeatherUpdateHours(value)
                appSettings.weatherUpdateIntervalHours = hours
                scheduler.scheduleWeatherUpdate()
                AppLogger.i(TAG, "Weather update interval updated: ${weatherLabel(hours)}")
                showToast(getString(R.string.settings_weather_interval_updated, weatherLabel(hours)))
                renderWeatherSpinner(hours)
            },
        )
    }

    /**
     * Numeric-input dialog for a custom interval (006 FR-033). Invalid input
     * shows a range error and keeps the dialog open; any dismissal re-renders
     * the spinner from the stored value.
     */
    private fun showCustomIntervalDialog(
        @StringRes title: Int,
        @StringRes range: Int,
        current: Int,
        min: Int,
        max: Int,
        onValue: (Int) -> Unit,
    ) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_custom_interval, null)
        dialogView.findViewById<TextView>(R.id.tv_custom_range).text = getString(range, min, max)
        val inputLayout = dialogView.findViewById<TextInputLayout>(R.id.til_custom_value)
        val input = dialogView.findViewById<TextInputEditText>(R.id.et_custom_value)
        input.setText(current.toString())
        input.setSelection(input.text?.length ?: 0)

        val dialog =
            AlertDialog.Builder(this)
                .setTitle(title)
                .setView(dialogView)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create()
        dialog.setOnDismissListener {
            // Re-renders from the stored value: no-op after a save, reverts
            // the "Custom…" selection after cancel/back.
            when (title) {
                R.string.settings_time_interval_label -> renderTimeSpinner(appSettings.timeSyncIntervalMinutes)
                else -> renderWeatherSpinner(appSettings.weatherUpdateIntervalHours)
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text?.toString()?.trim()?.toIntOrNull()
                if (value == null || value < min || value > max) {
                    inputLayout.error = getString(R.string.settings_custom_invalid, min, max)
                } else {
                    onValue(value)
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun timeLabel(minutes: Int): String = getString(R.string.settings_time_option, minutes)

    private fun weatherLabel(hours: Int): String = getString(R.string.settings_weather_option, hours)

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "SettingsActivity"
    }
}
