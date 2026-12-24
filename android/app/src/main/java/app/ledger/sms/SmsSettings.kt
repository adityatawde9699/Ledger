package app.ledger.sms

import android.content.Context

class SmsSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ledger_sms", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()
}
