package app.ledger.sms

import android.content.Context
import android.provider.Telephony
import java.util.concurrent.TimeUnit

/** Reads past bank messages from the SMS inbox (needs READ_SMS). */
object InboxScanner {
    fun scan(context: Context, days: Int): List<DetectedSms> {
        val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val found = mutableListOf<DetectedSms>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()),
            "${Telephony.Sms.DATE} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val sender = cursor.getString(0).orEmpty()
                val body = cursor.getString(1).orEmpty()
                val date = cursor.getLong(2)
                if (BankSms.looksLikeTransaction(sender, body)) found += DetectedSms(BankSms.id(sender, body, date), sender, body, date)
            }
        }
        return found
    }
}
