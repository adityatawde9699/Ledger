package app.ledger.ui

import android.content.Context
import app.ledger.LedgerApp

/** Small UI memory kept on the phone: snoozed insights, dismissed anomalies. */
object LocalPrefs {
    private val prefs get() = LedgerApp.instance.getSharedPreferences("ledger_ui", Context.MODE_PRIVATE)
    private const val WEEK_MS = 7L * 24 * 3600 * 1000

    fun snoozed(key: String): Boolean {
        val at = prefs.getLong("snooze:$key", 0)
        return at != 0L && System.currentTimeMillis() - at < WEEK_MS
    }

    fun snooze(key: String) = prefs.edit().putLong("snooze:$key", System.currentTimeMillis()).apply()

    fun dismissedAnomalies(): Set<String> = prefs.getStringSet("dismissed_anomalies", emptySet()) ?: emptySet()
    fun dismissAnomaly(id: String) =
        prefs.edit().putStringSet("dismissed_anomalies", dismissedAnomalies() + id).apply()

    fun feedbackGiven(id: String): String? = prefs.getString("feedback:$id", null)
    fun recordFeedback(id: String, value: String) = prefs.edit().putString("feedback:$id", value).apply()
}
