package app.ledger.core

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Entries saved while offline. Like the web app's queue, nothing is sent until you
 * press Sync, and an entry is only sent to the profile that created it.
 */
@Serializable
data class QueuedEntry(
    val id: String,
    val ownerId: String,
    val path: String,
    val body: String,
    val label: String,
    val amount: String,
    val createdAt: Long,
    val lastError: String? = null,
)

class OfflineQueue(context: Context) {
    private val prefs = context.getSharedPreferences("ledger_offline", Context.MODE_PRIVATE)
    private val serializer = ListSerializer(QueuedEntry.serializer())

    fun all(): List<QueuedEntry> = runCatching {
        LedgerJson.decodeFromString(serializer, prefs.getString("entries", "[]")!!)
    }.getOrDefault(emptyList())

    private fun write(entries: List<QueuedEntry>) =
        prefs.edit().putString("entries", LedgerJson.encodeToString(serializer, entries)).apply()

    fun add(entry: QueuedEntry) = write(all() + entry)
    fun remove(id: String) = write(all().filterNot { it.id == id })
    fun update(entry: QueuedEntry) = write(all().map { if (it.id == entry.id) entry else it })
}
