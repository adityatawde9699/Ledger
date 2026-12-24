package app.ledger.sms

import android.content.Context
import app.ledger.core.LedgerJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.security.MessageDigest

/**
 * Decides whether an SMS looks like a bank or UPI transaction. Ledger's server does the
 * real parsing; this only keeps OTPs, offers and personal messages off the phone's queue.
 */
object BankSms {
    // Indian bank senders look like "AD-HDFCBK", "VM-SBIUPI", "JD-ICICIT-S"; plain phone numbers are people.
    private val shortCode = Regex("^[A-Z]{2}-[A-Z0-9]{3,8}(-[A-Z])?$", RegexOption.IGNORE_CASE)
    private val amount = Regex("""(?:rs\.?|inr|₹|\$|usd|aed|gbp|eur)\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?""", RegexOption.IGNORE_CASE)
    private val transaction = Regex(
        """\b(debited|credited|debit|credit|spent|withdrawn|withdrawal|paid|received|sent|purchase|transferred|txn|transaction|upi|imps|neft|rtgs|a/c|acct)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val noise = Regex(
        """\b(otp|one[- ]time password|verification code|do not share|offer|cashback offer|pre-?approved|apply now|win|congratulations|recharge now|due reminder|will be debited|is due)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun looksLikeTransaction(sender: String, body: String): Boolean {
        val fromBusiness = shortCode.matches(sender.trim()) || sender.any { it.isLetter() }
        return fromBusiness && amount.containsMatchIn(body) && transaction.containsMatchIn(body) && !noise.containsMatchIn(body)
    }

    fun id(sender: String, body: String, @Suppress("UNUSED_PARAMETER") timestamp: Long = 0): String =
        MessageDigest.getInstance("SHA-256").digest("${sender.uppercase().substringAfter("-")}|${body.trim()}".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
}

@Serializable
data class DetectedSms(val id: String, val sender: String, val body: String, val receivedAt: Long)

/** Bank messages waiting for review (or for the network), kept only on this phone. */
class SmsQueue(context: Context) {
    private val prefs = context.getSharedPreferences("ledger_sms_queue", Context.MODE_PRIVATE)
    private val serializer = ListSerializer(DetectedSms.serializer())

    @Synchronized fun all(): List<DetectedSms> =
        runCatching { LedgerJson.decodeFromString(serializer, prefs.getString("items", "[]")!!) }.getOrDefault(emptyList())

    @Synchronized private fun write(items: List<DetectedSms>) =
        prefs.edit().putString("items", LedgerJson.encodeToString(serializer, items.sortedByDescending { it.receivedAt }.take(500))).apply()

    /** Adds messages not already queued or already handled; returns how many were new. */
    @Synchronized fun add(items: List<DetectedSms>): Int {
        val handled = prefs.getStringSet("handled", emptySet())!!
        val current = all()
        val known = current.map { it.id }.toSet() + handled
        val fresh = items.filter { it.id !in known }.distinctBy { it.id }
        if (fresh.isNotEmpty()) write(current + fresh)
        return fresh.size
    }

    /** Removes messages and remembers them so an inbox rescan doesn't queue them again. */
    @Synchronized fun handled(ids: Collection<String>) {
        val set = prefs.getStringSet("handled", emptySet())!!.toMutableSet().apply { addAll(ids) }
        // Keep the memory bounded; old ids fall out of the inbox scan window anyway.
        val trimmed = if (set.size > 5000) set.toList().takeLast(4000).toSet() else set
        prefs.edit().putStringSet("handled", trimmed).apply()
        write(all().filterNot { it.id in ids })
    }
}
