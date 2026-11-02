package com.example.smaclo.weather

import android.content.Context
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.smaclo.R
import com.google.android.material.textfield.TextInputEditText

/**
 * FR-009 dialog for entering or clearing the OpenWeatherMap API key.
 *
 * The raw input is normalized via [WeatherApiKey.normalize] before it is
 * handed to [onSave]; the caller persists it (e.g. via AppSettings) and the
 * dialog refreshes [statusView] to the configured/unconfigured message.
 * The key itself is never logged.
 */
object WeatherApiKeyDialog {
    /**
     * Status line message for the weather card.
     *
     * @param configured whether any usable API key is available
     * @return string resource for the configured/unconfigured status
     */
    fun statusMessageId(configured: Boolean): Int =
        if (configured) R.string.weather_api_key_status_set else R.string.weather_api_key_status_not_set

    /**
     * Show the API key dialog.
     *
     * @param context context used to build the dialog (an Activity in practice)
     * @param statusView weather-card status line refreshed after save/clear
     * @param storedKey currently stored runtime key (prefills the field; may be null)
     * @param isConfigured re-evaluated after save/clear to refresh the status line
     * @param onSave invoked with the normalized key when the user saves (null = unusable input)
     * @param onClear invoked when the user clears the stored key
     */
    fun show(
        context: Context,
        statusView: TextView,
        storedKey: String?,
        isConfigured: () -> Boolean,
        onSave: (String?) -> Unit,
        onClear: () -> Unit,
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_api_key, null)
        val input = dialogView.findViewById<TextInputEditText>(R.id.et_api_key)
        input.setText(storedKey.orEmpty())
        input.setSelection(input.text?.length ?: 0)

        AlertDialog.Builder(context)
            .setTitle(R.string.weather_api_key_title)
            .setView(dialogView)
            .setPositiveButton(R.string.weather_api_key_save) { _, _ ->
                onSave(WeatherApiKey.normalize(input.text?.toString()))
                statusView.setText(statusMessageId(isConfigured()))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.weather_api_key_clear) { _, _ ->
                onClear()
                statusView.setText(statusMessageId(isConfigured()))
            }
            .show()
    }
}
