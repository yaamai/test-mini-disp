package com.example.smaclo

import android.app.Application
import com.example.smaclo.connection.ConnectionManager
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.NotificationRuleStore

/**
 * Application entry point: seeds the persisted rule store (003 FR-016) and
 * the single connection owner (008 FR-037) before any component reads them,
 * so both survive process restarts (C6).
 */
class SmacloApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationRuleStore.attach(this)
        AppLogger.i(TAG, "Rule store attached (${NotificationRuleStore.rules.value.size} rule(s))")
        ConnectionManager.init(this)
    }

    companion object {
        private const val TAG = "SmacloApplication"
    }
}
