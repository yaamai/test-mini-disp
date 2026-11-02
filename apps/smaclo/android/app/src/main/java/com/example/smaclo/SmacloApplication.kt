package com.example.smaclo

import android.app.Application
import com.example.smaclo.log.AppLogger
import com.example.smaclo.notification.NotificationRuleStore

/**
 * Application entry point: seeds the persisted rule store (003 FR-016) before
 * any component reads it, so rules survive process restarts (C6).
 */
class SmacloApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationRuleStore.attach(this)
        AppLogger.i(TAG, "Rule store attached (${NotificationRuleStore.rules.value.size} rule(s))")
    }

    companion object {
        private const val TAG = "SmacloApplication"
    }
}
