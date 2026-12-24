package app.ledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.LedgerApp
import app.ledger.core.ApiException
import app.ledger.core.Fmt
import app.ledger.core.ImportJob
import app.ledger.core.LedgerJson
import app.ledger.core.MerchantAlias
import app.ledger.core.QueuedEntry
import app.ledger.core.ReceiptScan
import app.ledger.core.SmsMessages
import app.ledger.core.SplitInput
import app.ledger.core.SplitLine
import app.ledger.core.SplitResult
import app.ledger.core.StatementPreview
import app.ledger.core.Transaction
import app.ledger.core.TransactionInput
import app.ledger.core.TransactionPage
import app.ledger.core.n
import app.ledger.core.parseAmount
import app.ledger.core.s
import app.ledger.core.b
import app.ledger.ui.LocalSession
import app.ledger.ui.components.AmountField
import app.ledger.ui.components.CategoryDot
import app.ledger.ui.components.DateField
import app.ledger.ui.components.Field
import app.ledger.ui.components.Label
import app.ledger.ui.components.LedgerCard
import app.ledger.ui.components.LedgerSheet
import app.ledger.ui.components.LinkButton
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.Notice
import app.ledger.ui.components.Num
import app.ledger.ui.components.Pill
import app.ledger.ui.components.PrimaryButton
import app.ledger.ui.components.SecondaryButton
import app.ledger.ui.components.SelectField
import app.ledger.ui.components.SwitchRow
import app.ledger.ui.components.Tone
import app.ledger.ui.components.humanize
import app.ledger.ui.components.rememberCameraCapture
import app.ledger.ui.components.rememberDocumentPicker
import app.ledger.ui.components.rememberReceiptPicker
import app.ledger.ui.components.simpleOptions
import app.ledger.ui.theme.LedgerColors
import app.ledger.ui.theme.NumStyle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.util.UUID

private val CADENCES = listOf("weekly", "biweekly", "monthly", "quarterly")
private const val MAX_STATEMENT_BYTES = 10 * 1024 * 1024

private class Attachment(val bytes: ByteArray, val mime: String)

@Composable
fun QuickAddSheet(onDismiss: () -> Unit, onOpenImports: () -> Unit) {
    var mode by remember { mutableStateOf(0) }
    LedgerSheet("Add", onDismiss) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Manual", "Paste SMS", "Statement").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = mode == index, onClick = { mode = index },
                    shape = SegmentedButtonDefaults.itemShape(index, 3),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = LedgerColors.PrimarySoft, activeContentColor = LedgerColors.Primary,
                        inactiveContainerColor = LedgerColors.Surface, inactiveContentColor = LedgerColors.TextSecondary,
                        activeBorderColor = LedgerColors.BorderStrong, inactiveBorderColor = LedgerColors.BorderStrong,
                    ),
                ) { Text(label, maxLines = 1) }
            }
        }
        when (mode) {
            0 -> ManualEntry(onDone = onDismiss)
            1 -> SmsPaste(onDone = onDismiss)
            else -> StatementImport(onDone = onDismiss, onOpenImports = onOpenImports)
        }
    }
}

@Composable
private fun ManualEntry(onDone: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val queue = LedgerApp.instance.offline
    var amount by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("expense") }
    var category by remember { mutableStateOf("Other") }
    var description by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(session.accounts.firstOrNull()?.id ?: "") }
    var date by remember { mutableStateOf<String?>(Fmt.today()) }
    var status by remember { mutableStateOf("posted") }
    var notes by remember { mutableStateOf("") }
    var split by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf(SplitDraft("Other", ""), SplitDraft("Other", "")) }
    var recurring by remember { mutableStateOf(false) }
    var cadence by remember { mutableStateOf("monthly") }
    var nextDue by remember { mutableStateOf<String?>(null) }
    var attachment by remember { mutableStateOf<Attachment?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var queued by remember { mutableStateOf(queue.all().filter { it.ownerId == session.profile?.id }) }
    var syncing by remember { mutableStateOf(false) }
    val merchantCategories = remember { mutableStateMapOf<String, String>() }
    val merchants = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        val aliases = runCatching { api.get<List<MerchantAlias>>("/merchant-aliases") }.getOrDefault(emptyList())
        val recent = runCatching { api.get<TransactionPage>("/transactions?limit=50") }.getOrNull()?.items.orEmpty()
        recent.reversed().filter { it.type == "expense" }.forEach { merchantCategories[it.title.lowercase()] = it.category }
        merchants.addAll((aliases.map { it.canonical } + recent.map { it.title }).distinct().take(80))
    }

    fun scan(bytes: ByteArray, mime: String) {
        attachment = Attachment(bytes, mime)
        scope.launch {
            scanning = true
            try {
                val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("file", "receipt", bytes.toRequestBody(mime.toMediaType())).build()
                val result: ReceiptScan = api.upload("/receipts/scan", body)
                amount = result.amount.stripTrailingZeros().toPlainString()
                description = result.merchant_normalized ?: result.description
                category = result.category
                date = result.date
                type = result.type
                messenger.show("Receipt scanned. Check the details before saving.")
            } catch (e: Exception) {
                messenger.show("${e.message ?: "Could not scan the receipt"}. The photo is still attached for saving.")
            } finally {
                scanning = false
            }
        }
    }
    val camera = rememberCameraCapture { scan(it, "image/jpeg") }
    val gallery = rememberReceiptPicker { bytes, mime -> scan(bytes, mime) }

    val categories = if (type == "income") session.incomeCategories() else session.allCategories()
    val total = parseAmount(amount)
    val splitTotal = lines.mapNotNull { parseAmount(it.amount) }.fold(BigDecimal.ZERO, BigDecimal::add)
    val splitOk = !split || (lines.all { parseAmount(it.amount) != null && it.category.isNotBlank() } && total != null && splitTotal.compareTo(total) == 0)
    val canSave = total != null && description.isNotBlank() && date != null && splitOk && (!recurring || nextDue != null)

    fun save() {
        val requestId = UUID.randomUUID().toString()
        val (path, body) = if (split) {
            "/transactions/split" to LedgerJson.encodeToString(SplitInput.serializer(), SplitInput(
                date = date!!, status = status, amount = total!!, description = description.trim(),
                account_id = accountId.ifBlank { null }, client_request_id = requestId,
                lines = lines.map { SplitLine(it.category, parseAmount(it.amount)!!) },
            ))
        } else {
            "/transactions" to LedgerJson.encodeToString(TransactionInput.serializer(), TransactionInput(
                date = date!!, type = type, status = status, category = category, amount = total!!, description = description.trim(),
                source = if (accountId.isBlank()) "cash" else "manual", source_ref = "offline:$requestId",
                account_id = accountId.ifBlank { null }, notes = notes.ifBlank { null },
            ))
        }
        scope.launch {
            saving = true
            try {
                val saved = api.request("POST", path, body.toRequestBody(app.ledger.core.Api.JSON))
                val txId = if (split) api.decode(SplitResult.serializer(), saved).items.first().id
                else api.decode(Transaction.serializer(), saved).id
                attachment?.let { file ->
                    runCatching {
                        val parts = MultipartBody.Builder().setType(MultipartBody.FORM)
                            .addFormDataPart("file", "receipt", file.bytes.toRequestBody(file.mime.toMediaType())).build()
                        api.upload<JsonObject>("/transactions/$txId/receipt", parts)
                    }.onFailure { messenger.show("Saved, but the receipt didn't upload: ${it.message}") }
                }
                if (recurring && !split && type == "expense" && status == "posted") {
                    runCatching {
                        api.postJson("/recurring", buildJsonObject {
                            put("description", description.trim()); put("category", category); put("cadence", cadence)
                            listOf("average_amount", "minimum_amount", "maximum_amount").forEach { put(it, total!!.toPlainString()) }
                            put("next_expected", nextDue); put("confidence", 1.0); put("status", "active"); put("confirmed", true)
                        })
                    }.onFailure { messenger.show("Saved, but the recurring rule wasn't created: ${it.message}") }
                }
                messenger.show("Transaction added")
                session.changed()
                onDone()
            } catch (e: ApiException) {
                if (e.status == 0) {
                    queue.add(QueuedEntry(requestId, session.profile?.id.orEmpty(), path, body, description.trim(), total!!.toPlainString(), System.currentTimeMillis()))
                    queued = queue.all().filter { it.ownerId == session.profile?.id }
                    messenger.show("No connection. Entry saved on this phone; sync it when you're back online." +
                        if (attachment != null) " The receipt wasn't kept." else "")
                    onDone()
                } else messenger.show(e.message ?: "Couldn't save")
            } finally {
                saving = false
            }
        }
    }

    if (queued.isNotEmpty()) {
        Notice("${queued.size} entr${if (queued.size == 1) "y is" else "ies are"} saved on this phone and not yet in Ledger.", Tone.Warning) {
            queued.forEach { entry ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${entry.label} · ${Fmt.money(entry.amount.toBigDecimalOrNull())}", style = MaterialTheme.typography.bodySmall,
                            color = LedgerColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        entry.lastError?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = LedgerColors.Negative) }
                    }
                    IconButton(onClick = { queue.remove(entry.id); queued = queue.all().filter { it.ownerId == session.profile?.id } }) {
                        Icon(Icons.Outlined.Delete, "Discard unsynced ${entry.label}", tint = LedgerColors.TextSecondary)
                    }
                }
            }
            LinkButton(if (syncing) "Syncing…" else "Sync now", {
                scope.launch {
                    syncing = true
                    var done = 0
                    queued.forEach { entry ->
                        try {
                            api.request("POST", entry.path, entry.body.toRequestBody(app.ledger.core.Api.JSON))
                            queue.remove(entry.id); done++
                        } catch (e: ApiException) {
                            // A 409 means the server already has it (same request id): drop it from the queue.
                            if (e.status == 409) { queue.remove(entry.id); done++ } else queue.update(entry.copy(lastError = e.message))
                        }
                    }
                    queued = queue.all().filter { it.ownerId == session.profile?.id }
                    syncing = false
                    messenger.show(if (done > 0) "$done offline entr${if (done == 1) "y" else "ies"} synced" else "Nothing synced; check the errors above")
                    if (done > 0) session.changed()
                }
            }, color = LedgerColors.Warning)
        }
    }

    // Amount, large, like the web keypad display.
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Fmt.symbol(), style = NumStyle.copy(fontSize = 32.sp, color = LedgerColors.TextSecondary))
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = amount,
                onValueChange = { text -> amount = text.filter { it.isDigit() || it == '.' || it == ',' }.take(14) },
                textStyle = NumStyle.copy(fontSize = 44.sp, fontWeight = FontWeight.Medium, color = LedgerColors.Text, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                cursorBrush = SolidColor(LedgerColors.Primary),
                decorationBox = { inner ->
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        if (amount.isEmpty()) Text("0", style = NumStyle.copy(fontSize = 44.sp, color = LedgerColors.TextMuted))
                        inner()
                    }
                },
                modifier = Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Min).widthIn(min = 32.dp, max = 260.dp).semantics { contentDescription = "Amount in ${Fmt.displayCurrency}" },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(if (scanning) "Scanning…" else "Camera", camera, enabled = !scanning)
            SecondaryButton("Photo", gallery, enabled = !scanning)
        }
        if (scanning) CircularProgressIndicator(Modifier.padding(top = 8.dp), color = LedgerColors.Primary, strokeWidth = 2.dp)
        attachment?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Receipt attached", style = MaterialTheme.typography.bodySmall)
                LinkButton("Remove", { attachment = null }, color = LedgerColors.TextSecondary)
            }
        }
    }

    Label("Type")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("expense", "income", "refund", "reimbursement", "transfer").forEach { value ->
            Chip(humanize(value), type == value) {
                type = value
                if (value == "income" && category !in session.incomeCategories()) category = session.incomeCategories().first()
                if (value != "expense") { split = false; recurring = false }
            }
        }
    }

    if (!split) {
        Label("Category")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { name -> Chip(name, category == name, dot = name) { category = name } }
        }
    }

    Field("Merchant / description", description, { text ->
        description = text.take(500)
        merchantCategories[text.trim().lowercase()]?.let { category = it }
    }, placeholder = "Who was this with?")
    val suggestions = if (description.length >= 2) merchants.filter { it.contains(description, ignoreCase = true) && !it.equals(description, true) }.take(5) else emptyList()
    if (suggestions.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { name ->
                Chip(name, false) {
                    description = name
                    merchantCategories[name.lowercase()]?.let { category = it }
                }
            }
        }
    }
    SelectField("Account", listOf("" to "Cash / no account") + session.accounts.map { it.id to it.name }, accountId, { accountId = it })
    DateField("Date", date, { date = it ?: date })
    SelectField("Status", TX_STATUSES, status, { status = it })
    if (!split) Field("Notes (optional)", notes, { notes = it.take(5000) }, singleLine = false)

    if (type == "expense") {
        SwitchRow("Split across categories", split, { split = it; if (it) recurring = false })
        if (split) {
            lines.forEachIndexed { index, line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectField("Category", session.expenseCategories().map { it to it }, line.category,
                        { lines[index] = line.copy(category = it) }, modifier = Modifier.weight(1.2f))
                    AmountField("Amount", line.amount, { lines[index] = line.copy(amount = it) }, modifier = Modifier.weight(1f))
                    if (lines.size > 2) IconButton(onClick = { lines.removeAt(index) }) { Icon(Icons.Outlined.Delete, "Remove line ${index + 1}") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (lines.size < 10) LinkButton("Add line", { lines.add(SplitDraft("Other", "")) })
                Spacer(Modifier.weight(1f))
                Text("${Fmt.money(splitTotal)} of ${Fmt.money(total ?: BigDecimal.ZERO)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (total != null && splitTotal.compareTo(total) == 0) LedgerColors.Positive else LedgerColors.Warning)
            }
        }
        if (!split && status == "posted") {
            SwitchRow("Repeats (recurring bill)", recurring, { recurring = it }, description = "Ledger reserves money for it before the due date")
            if (recurring) {
                SelectField("How often", simpleOptions(CADENCES), cadence, { cadence = it })
                DateField("Next due", nextDue, { nextDue = it })
            }
        }
    }
    PrimaryButton("Save", ::save, Modifier.fillMaxWidth(), enabled = canSave, busy = saving)
}

private data class SplitDraft(val category: String, val amount: String)

@Composable
private fun Chip(label: String, selected: Boolean, dot: String? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = dot?.let { { CategoryDot(it, 8.dp) } },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary,
            containerColor = LedgerColors.BgDeep, labelColor = LedgerColors.TextSecondary,
        ),
        border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = LedgerColors.Border,
            selectedBorderColor = LedgerColors.Primary.copy(alpha = 0.4f)),
    )
}

@Composable
private fun SmsPaste(onDone: () -> Unit) {
    val session = LocalSession.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Text("Paste UPI or bank SMS messages, one per line. To import them as they arrive, turn on SMS import from More.",
        style = MaterialTheme.typography.bodySmall)
    Field("SMS messages", text, { text = it }, singleLine = false, minLines = 6,
        placeholder = "Rs.250.00 debited from A/c XX1234 on 24-12-26 to VPA …")
    PrimaryButton("Import messages", busy = busy, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
        val messages = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(100)
        scope.launch {
            busy = true
            try {
                val saved: List<Transaction> = session.api.post("/imports/sms", SmsMessages(messages))
                messenger.show(if (saved.isEmpty()) "No new transactions found in those messages"
                    else "Imported ${saved.size} transaction${if (saved.size == 1) "" else "s"}")
                if (saved.isNotEmpty()) { session.changed(); onDone() }
            } catch (e: Exception) {
                messenger.show(e.message ?: "Couldn't import messages")
            } finally {
                busy = false
            }
        }
    })
}

@Composable
private fun StatementImport(onDone: () -> Unit, onOpenImports: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var accountId by remember { mutableStateOf(session.accounts.firstOrNull()?.id ?: "") }
    var file by remember { mutableStateOf<app.ledger.ui.components.PickedFile?>(null) }
    var preview by remember { mutableStateOf<StatementPreview?>(null) }
    var busy by remember { mutableStateOf(false) }
    val excluded = remember { mutableStateListOf<String>() }
    val edits = remember { mutableStateMapOf<String, Map<String, String>>() }
    var editing by remember { mutableStateOf<JsonObject?>(null) }

    fun parts(f: app.ledger.ui.components.PickedFile, extra: MultipartBody.Builder.() -> Unit = {}) =
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", f.name, f.bytes.toRequestBody(f.mime.toMediaType()))
            .apply { if (accountId.isNotBlank()) addFormDataPart("account_id", accountId) }
            .apply(extra).build()

    val pick = rememberDocumentPicker(
        arrayOf("text/csv", "text/comma-separated-values", "application/pdf", "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.oasis.opendocument.spreadsheet",
            "application/octet-stream", "text/plain"),
        MAX_STATEMENT_BYTES,
    ) { picked ->
        file = picked
        preview = null
        excluded.clear(); edits.clear()
        scope.launch {
            busy = true
            try { preview = api.upload("/imports/statement/preview", parts(picked)) }
            catch (e: Exception) { messenger.show(e.message ?: "Couldn't read that statement"); file = null }
            finally { busy = false }
        }
    }

    Text("Upload a CSV, Excel, ODS or PDF statement (up to 10 MB). You'll see the rows before anything is saved.",
        style = MaterialTheme.typography.bodySmall)
    SelectField("Import into account", listOf("" to "No account") + session.accounts.map { it.id to it.name }, accountId,
        { accountId = it }, )
    if (preview == null) {
        PrimaryButton(if (busy) "Reading statement…" else "Choose statement file", pick, Modifier.fillMaxWidth(), busy = busy)
        LinkButton("See past imports", onOpenImports, color = LedgerColors.TextSecondary)
        return
    }
    val p = preview!!
    val rows = p.preview
    val included = rows.count { !(it.b("duplicate") ?: false) && it.s("fingerprint") !in excluded }
    Text("${p.file_name} · ${p.row_count} rows" + if (p.duplicate_count > 0) " · ${p.duplicate_count} already in Ledger" else "",
        style = MaterialTheme.typography.titleSmall)
    p.warnings.forEach { Notice(it, Tone.Warning) }
    if (p.row_count > rows.size) Text("Showing the first ${rows.size} rows. All rows are imported.", style = MaterialTheme.typography.labelSmall)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEach { row ->
            val fp = row.s("fingerprint") ?: ""
            val duplicate = row.b("duplicate") ?: false
            val edit = edits[fp].orEmpty()
            val on = !duplicate && fp !in excluded
            val type = edit["type"] ?: row.s("type") ?: "expense"
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(LedgerColors.BgDeep)
                    .clickable(enabled = !duplicate) { editing = row }.padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, enabled = !duplicate, onCheckedChange = { if (it) excluded.remove(fp) else excluded.add(fp) },
                    colors = CheckboxDefaults.colors(checkedColor = LedgerColors.Primary, checkmarkColor = LedgerColors.PrimaryInk))
                Column(Modifier.weight(1f)) {
                    Text(edit["merchant_normalized"]?.ifBlank { null } ?: row.s("merchant_normalized") ?: row.s("description").orEmpty(),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (on) LedgerColors.Text else LedgerColors.TextMuted)
                    Text(listOfNotNull(Fmt.day(row.s("date").orEmpty()), edit["category"] ?: row.s("category"),
                        if (duplicate) "Already imported" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
                val amount = row.n("amount") ?: BigDecimal.ZERO
                Num((if (type in listOf("income", "refund", "reimbursement")) "+" else "−") + Fmt.money(amount),
                    color = if (on) (if (type == "income") LedgerColors.Positive else LedgerColors.Text) else LedgerColors.TextMuted)
                Spacer(Modifier.width(8.dp))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Import $included row${if (included == 1) "" else "s"}", busy = busy, enabled = included > 0, modifier = Modifier.weight(1f), onClick = {
            val f = file ?: return@PrimaryButton
            scope.launch {
                busy = true
                try {
                    val overrides = buildJsonObject {
                        edits.forEach { (fp, fields) -> put(fp, buildJsonObject { fields.forEach { (k, v) -> put(k, v) } }) }
                    }
                    val excludedJson = kotlinx.serialization.json.JsonArray(excluded.map { JsonPrimitive(it) })
                    val job: ImportJob = api.upload("/imports/statement", parts(f) {
                        addFormDataPart("excluded_row_fingerprints", excludedJson.toString())
                        addFormDataPart("review_overrides", overrides.toString())
                    })
                    messenger.show(when (job.status) {
                        "done" -> "This statement was already imported; no duplicate rows were added."
                        "failed" -> "This statement was already attempted and failed. Check Statement imports to retry it."
                        else -> "Statement processing started. Progress shows on the dashboard."
                    })
                    session.changed()
                    onDone()
                } catch (e: Exception) {
                    messenger.show(e.message ?: "Failed to import statement")
                } finally {
                    busy = false
                }
            }
        })
        SecondaryButton("Choose another", { preview = null; file = null }, Modifier.weight(1f))
    }

    editing?.let { row ->
        val fp = row.s("fingerprint") ?: ""
        val current = edits[fp].orEmpty()
        var merchant by remember(fp) { mutableStateOf(current["merchant_normalized"] ?: row.s("merchant_normalized") ?: "") }
        var category by remember(fp) { mutableStateOf(current["category"] ?: row.s("category") ?: "Other") }
        var type by remember(fp) { mutableStateOf(current["type"] ?: row.s("type") ?: "expense") }
        LedgerSheet("Edit row", onDismiss = { editing = null }) {
            Text(row.s("description").orEmpty(), style = MaterialTheme.typography.bodySmall)
            Field("Merchant", merchant, { merchant = it.take(200) })
            SelectField("Category", (session.allCategories() + category).distinct().map { it to it }, category, { category = it })
            SelectField("Type", simpleOptions(TX_TYPES), type, { type = it })
            PrimaryButton("Done", {
                edits[fp] = mapOf("merchant_normalized" to merchant.trim(), "category" to category, "type" to type)
                editing = null
            }, Modifier.fillMaxWidth())
        }
    }
}
