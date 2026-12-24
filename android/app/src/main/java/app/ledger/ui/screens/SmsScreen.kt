package app.ledger.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.ledger.LedgerApp
import app.ledger.sms.DetectedSms
import app.ledger.sms.InboxScanner
import app.ledger.sms.SmsQueue
import app.ledger.sms.SmsWorker
import app.ledger.core.Fmt
import app.ledger.ui.LocalSession
import app.ledger.ui.components.*
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

@Composable
fun SmsScreen() {
    val context = LocalContext.current
    val session = LocalSession.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val settings = LedgerApp.instance.sms
    val queue = remember { SmsQueue(context) }
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var canReceive by remember { mutableStateOf(granted(Manifest.permission.RECEIVE_SMS)) }
    var canRead by remember { mutableStateOf(granted(Manifest.permission.READ_SMS)) }
    var enabled by remember { mutableStateOf(settings.enabled && canReceive) }
    var auto by remember { mutableStateOf(settings.autoImport) }
    val pending = remember { mutableStateListOf<DetectedSms>().apply { addAll(queue.all()) } }
    val selected = remember { mutableStateListOf<String>().apply { addAll(pending.map { it.id }) } }
    var scanning by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var scanDays by remember { mutableStateOf("30") }

    fun refresh() {
        val items = queue.all()
        pending.clear(); pending.addAll(items)
        selected.retainAll(items.map { it.id }.toSet())
    }
    LaunchedEffect(Unit) { SmsWorker.clearNotification(context) }

    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        canReceive = granted(Manifest.permission.RECEIVE_SMS)
        canRead = granted(Manifest.permission.READ_SMS)
        if (canReceive) { enabled = true; settings.enabled = true; SmsWorker.createChannel(context); messenger.show("SMS import is on") }
        else messenger.show("Ledger needs SMS permission to see bank messages. You can allow it in Settings › Apps › Ledger › Permissions.")
    }

    fun scan() = scope.launch {
        scanning = true
        val found = withContext(Dispatchers.IO) { runCatching { InboxScanner.scan(context, scanDays.toInt()) } }
        found.onSuccess { list ->
            val added = queue.add(list)
            refresh()
            list.forEach { if (it.id !in selected && pending.any { p -> p.id == it.id }) selected.add(it.id) }
            messenger.show(if (list.isEmpty()) "No bank messages found in the last $scanDays days"
                else "$added new bank message${if (added == 1) "" else "s"} found" + if (added < list.size) " (${list.size - added} already handled)" else "")
        }.onFailure { messenger.show(it.message ?: "Couldn't read the inbox") }
        scanning = false
    }

    ScreenList {
        item("header") { PageHeader("SMS import", "Turn bank and UPI messages on this phone into transactions") }
        item("how") {
            Notice("Messages are checked on your phone. Only ones that look like bank or UPI transactions are kept, and nothing is sent to Ledger until you import it" +
                " (unless you turn on automatic import). OTPs and offers are ignored.", Tone.Info)
        }
        item("settings") {
            LedgerCard {
                SwitchRow("Watch for new bank messages", enabled, { on ->
                    if (on && !canReceive) {
                        askPermissions.launch(buildList {
                            add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.READ_SMS)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }.toTypedArray())
                    } else { enabled = on; settings.enabled = on }
                }, description = if (canReceive) "Ledger notifies you when a bank message arrives" else "Needs permission to receive SMS")
                SwitchRow("Import automatically", auto, { auto = it; settings.autoImport = it }, enabled = enabled,
                    description = "Skip the review step and add transactions as messages arrive. You can still fix them in Activity.")
            }
        }
        item("scan") {
            LedgerCard {
                Text("Look through past messages", style = MaterialTheme.typography.titleSmall)
                Text("Find bank messages already in your inbox.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectField("Period", listOf("7" to "7 days", "30" to "30 days", "90" to "90 days", "180" to "6 months"), scanDays, { scanDays = it }, Modifier.weight(1f))
                    PrimaryButton(if (scanning) "Scanning…" else "Scan inbox", {
                        if (canRead) scan() else askPermissions.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                    }, busy = scanning)
                }
            }
        }
        if (pending.isEmpty()) {
            item("empty") { EmptyState("Nothing to review", "Bank messages Ledger finds will appear here for you to check before importing.") }
        } else {
            item("review-h") {
                SectionHeader("To review (${pending.size})") {
                    LinkButton(if (selected.size == pending.size) "Select none" else "Select all", {
                        if (selected.size == pending.size) selected.clear() else { selected.clear(); selected.addAll(pending.map { it.id }) }
                    })
                }
            }
            items(pending, key = { it.id }) { sms ->
                LedgerCard(onClick = { if (sms.id in selected) selected.remove(sms.id) else selected.add(sms.id) }, padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(sms.id in selected, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = LedgerColors.Primary, checkmarkColor = LedgerColors.PrimaryInk))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(sms.sender, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                Text(Fmt.dateTime(Instant.ofEpochMilli(sms.receivedAt).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text(sms.body, style = MaterialTheme.typography.bodySmall, color = LedgerColors.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item("actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Import ${selected.size}", busy = importing, enabled = selected.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                        scope.launch {
                            importing = true
                            val chosen = pending.filter { it.id in selected }
                            try {
                                val created = SmsWorker.send(chosen)
                                messenger.show(if (created == 0) "No new transactions; they may already be in Ledger"
                                    else "Added $created transaction${if (created == 1) "" else "s"}")
                                if (created > 0) session.changed()
                            } catch (e: Exception) { messenger.show(e.message ?: "Couldn't import messages") }
                            refresh()
                            importing = false
                        }
                    })
                    SecondaryButton("Dismiss", {
                        queue.handled(selected.toList()); refresh(); messenger.show("Dismissed")
                    }, Modifier.weight(1f), enabled = selected.isNotEmpty() && !importing)
                }
            }
        }
    }
}
