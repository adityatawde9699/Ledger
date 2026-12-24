package app.ledger.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import app.ledger.LedgerApp

/** Picks bank transaction messages out of incoming SMS and queues them for Ledger. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!LedgerApp.instance.sms.enabled) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // A long SMS arrives in several parts from the same sender.
        val messages = parts.groupBy { it.displayOriginatingAddress.orEmpty() }.map { (sender, pieces) ->
            val body = pieces.joinToString("") { it.displayMessageBody.orEmpty() }
            val time = System.currentTimeMillis()
            DetectedSms(BankSms.id(sender, body, time), sender, body, time)
        }.filter { BankSms.looksLikeTransaction(it.sender, it.body) }
        if (messages.isEmpty()) return
        if (SmsQueue(context).add(messages) > 0) SmsWorker.enqueue(context)
    }
}
