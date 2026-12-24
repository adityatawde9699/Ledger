package app.ledger.sms

import android.content.Context

class SmsSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ledger_sms", Context.MODE_PRIVATE)

    /** Watch incoming SMS for bank transactions. */
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** Send detected messages to Ledger straight away instead of waiting for review. */
    var autoImport: Boolean
        get() = prefs.getBoolean("auto_import", false)
        set(value) = prefs.edit().putBoolean("auto_import", value).apply()
}
