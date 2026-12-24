package app.ledger.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.core.ApiException
import app.ledger.core.Fmt
import app.ledger.core.Transaction
import app.ledger.core.TransactionInput
import app.ledger.core.TransactionPage
import app.ledger.core.parseAmount
import app.ledger.ui.LocalSession
import app.ledger.ui.components.Amount
import app.ledger.ui.components.AmountField
import app.ledger.ui.components.CategoryDot
import app.ledger.ui.components.ConfirmDialog
import app.ledger.ui.components.DateField
import app.ledger.ui.components.EmptyState
import app.ledger.ui.components.ErrorState
import app.ledger.ui.components.Field
import app.ledger.ui.components.Label
import app.ledger.ui.components.LedgerSheet
import app.ledger.ui.components.LinkButton
import app.ledger.ui.components.LoadingState
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.Num
import app.ledger.ui.components.Pill
import app.ledger.ui.components.PrimaryButton
import app.ledger.ui.components.ScreenList
import app.ledger.ui.components.SecondaryButton
import app.ledger.ui.components.SelectField
import app.ledger.ui.components.humanize
import app.ledger.ui.components.rememberReceiptPicker
import app.ledger.ui.components.simpleOptions
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val FILTERS = listOf(
    "All", "Expenses", "Income", "Refunds", "Reimbursements", "Transfers", "Pending", "Excluded", "Needs review", "Recurring",
)

val TX_TYPES = listOf("expense", "income", "refund", "reimbursement", "transfer")
val TX_STATUSES = listOf("posted" to "Posted", "pending" to "Pending", "excluded" to "Excluded from totals")

/** Maps a filter passed from another screen ("pending", a category name) onto this screen's filters. */
private fun initialFilterFor(value: String?): Pair<String, String?> = when (value) {
    null, "All" -> "All" to null
    "pending" -> "Pending" to null
    "Other" -> "Needs review" to null
    in FILTERS -> value to null
    else -> "All" to value   // a category from the dashboard
}

private fun Transaction.input(category: String = this.category, status: String = this.status) = TransactionInput(
    date = date, type = type, status = status, category = category, amount = amount, description = description,
    source = source, source_ref = source_ref, account_id = account_id, tags = tags, notes = notes,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionsScreen(initialFilter: String?, startSearch: Boolean) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val (startFilter, startCategory) = remember(initialFilter) { initialFilterFor(initialFilter) }
    var filter by rememberSaveable { mutableStateOf(startFilter) }
    var category by rememberSaveable { mutableStateOf(startCategory) }
    var search by rememberSaveable { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<Transaction>() }
    var cursor by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateListOf<String>() }
    var undoIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var categoryPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Transaction?>(null) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    // Search after a short pause in typing.
    LaunchedEffect(search) { delay(350); query = search.trim() }

    suspend fun load(reset: Boolean) {
        if (reset) { loading = items.isEmpty(); cursor = null }
        error = null
        try {
            val params = buildList {
                add("limit=50")
                if (query.isNotEmpty()) add("search=" + URLEncoder.encode(query, "UTF-8"))
                when (filter) {
                    "Expenses" -> add("type=expense"); "Income" -> add("type=income"); "Refunds" -> add("type=refund")
                    "Reimbursements" -> add("type=reimbursement"); "Transfers" -> add("type=transfer")
                    "Pending" -> add("status=pending"); "Excluded" -> add("status=excluded")
                    "Needs review" -> add("category=Other"); "Recurring" -> add("category=Subscriptions")
                }
                category?.let { add("category=" + URLEncoder.encode(it, "UTF-8")) }
                if (!reset) cursor?.let { add("cursor=$it") }
            }
            val page: TransactionPage = api.get("/transactions?" + params.joinToString("&"))
            if (reset) items.clear()
            items.addAll(page.items)
            cursor = page.next_cursor
            hasMore = page.has_more
        } catch (e: Exception) {
            if (items.isEmpty()) error = e.message else messenger.show(e.message ?: "Couldn't load more")
        } finally {
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(filter, category, query, session.dataVersion) { selected.clear(); load(reset = true) }
    LaunchedEffect(startSearch) { if (startSearch) runCatching { focus.requestFocus() } }

    // Load the next page when the list nears its end.
    LaunchedEffect(listState, hasMore) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last -> if (hasMore && !loading && last >= listState.layoutInfo.totalItemsCount - 5) load(reset = false) }
    }

    fun bulk(done: String, change: (Transaction) -> TransactionInput) {
        val targets = items.filter { it.id in selected }
        scope.launch {
            busy = true
            val ok = messenger.attempt {
                coroutineScope { targets.map { tx -> async { api.put<Transaction>("/transactions/${tx.id}", change(tx)) } }.awaitAll() }
            }
            busy = false
            if (ok) {
                messenger.show(done)
                undoIds = targets.map { it.id }
                selected.clear()
                session.changed()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        ScreenList(
            refreshing = refreshing,
            onRefresh = { refreshing = true; scope.launch { load(reset = true) } },
            state = listState,
            bottomPadding = if (selected.isNotEmpty() || undoIds.isNotEmpty()) 120.dp else 24.dp,
        ) {
            item("title") {
                Text("Activity", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
            }
            item("search") {
                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    placeholder = { Text("Search merchants, notes, amounts", color = LedgerColors.TextMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LedgerColors.Primary, unfocusedBorderColor = LedgerColors.BorderStrong,
                        focusedContainerColor = LedgerColors.Surface, unfocusedContainerColor = LedgerColors.Surface,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            item("filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    category?.let { name ->
                        FilterChip(selected = true, onClick = { category = null }, label = { Text(name) },
                            trailingIcon = { Icon(Icons.Outlined.Close, "Remove $name filter", Modifier.size(16.dp)) },
                            colors = chipColors(), border = null)
                    }
                    FILTERS.forEach { name ->
                        FilterChip(selected = filter == name, onClick = { filter = name }, label = { Text(name) }, colors = chipColors(),
                            border = FilterChipDefaults.filterChipBorder(true, filter == name, borderColor = LedgerColors.Border,
                                selectedBorderColor = LedgerColors.Primary.copy(alpha = 0.4f)))
                    }
                }
            }
            when {
                loading -> item("loading") { LoadingState() }
                error != null -> item("error") { ErrorState(error!!, onRetry = { scope.launch { load(reset = true) } }) }
                items.isEmpty() -> item("empty") {
                    EmptyState("No activity found", if (query.isNotEmpty() || filter != "All" || category != null)
                        "Nothing matches this search or filter." else "Add a transaction or import a statement to see it here.")
                }
                else -> {
                    item("hint") {
                        Text(if (selected.isEmpty()) "Tap to open · long-press to select several" else "${selected.size} selected",
                            style = MaterialTheme.typography.labelSmall)
                    }
                    items.groupBy { it.date }.forEach { (date, group) ->
                        item("h-$date") { DayHeader(date, group) }
                        group.forEach { tx ->
                            item(tx.id) {
                                TransactionRow(
                                    tx, selected = tx.id in selected, selecting = selected.isNotEmpty(),
                                    accountName = session.accounts.firstOrNull { it.id == tx.account_id }?.name,
                                    onClick = {
                                        if (selected.isNotEmpty()) { if (tx.id in selected) selected.remove(tx.id) else selected.add(tx.id) }
                                        else open = tx
                                    },
                                    onLongClick = { if (tx.id !in selected) selected.add(tx.id) },
                                )
                            }
                        }
                    }
                    if (hasMore) item("more") { LoadingState(label = "Loading more") }
                }
            }
        }

        // Bulk actions and undo float above the list.
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
            if (selected.isNotEmpty()) {
                Surface(color = LedgerColors.Surface2, shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${selected.size} selected", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            LinkButton("Select all", { items.forEach { if (it.id !in selected) selected.add(it.id) } }, color = LedgerColors.TextSecondary)
                            IconButton(onClick = { selected.clear() }) { Icon(Icons.Outlined.Close, "Clear selection") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            SecondaryButton("Fix category", { categoryPicker = true }, enabled = !busy)
                            SecondaryButton("Confirm", { bulk("Transactions confirmed") { it.input(status = "posted") } }, enabled = !busy)
                            SecondaryButton("Exclude", { bulk("Transactions excluded from totals") { it.input(status = "excluded") } }, enabled = !busy)
                            SecondaryButton("Delete", { confirmDelete = true }, enabled = !busy, color = LedgerColors.Negative)
                        }
                    }
                }
            } else if (undoIds.isNotEmpty()) {
                Surface(color = LedgerColors.Surface2, shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Last bulk change applied to ${undoIds.size} transaction${if (undoIds.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        LinkButton(if (busy) "Undoing…" else "Undo", {
                            scope.launch {
                                busy = true
                                val ids = undoIds
                                if (messenger.attempt { coroutineScope { ids.map { async { api.postJson("/transactions/$it/undo") } }.awaitAll() } }) {
                                    messenger.show("Undid changes to ${ids.size} transaction${if (ids.size == 1) "" else "s"}")
                                    undoIds = emptyList()
                                    session.changed()
                                }
                                busy = false
                            }
                        })
                        IconButton(onClick = { undoIds = emptyList() }) { Icon(Icons.Outlined.Close, "Dismiss undo message") }
                    }
                }
            }
        }
    }

    if (categoryPicker) {
        LedgerSheet("Choose a category", onDismiss = { categoryPicker = false }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                session.allCategories().forEach { name ->
                    FilterChip(selected = false, onClick = {
                        categoryPicker = false
                        bulk("Updated ${selected.size} transactions") { it.input(category = name) }
                    }, label = { Text(name) }, leadingIcon = { CategoryDot(name) }, colors = chipColors())
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            "Delete ${selected.size} transaction${if (selected.size == 1) "" else "s"}?",
            "They'll be removed from your ledger and totals. This can't be undone.",
            "Delete", destructive = true, onDismiss = { confirmDelete = false },
            onConfirm = {
                scope.launch {
                    busy = true
                    val ids = selected.toList()
                    if (messenger.attempt {
                            api.postJson("/transactions/bulk-delete", buildJsonObject {
                                putJsonArray("transaction_ids") { ids.forEach { add(JsonPrimitive(it)) } }
                            })
                        }) {
                        messenger.show("Deleted ${ids.size} transaction${if (ids.size == 1) "" else "s"}")
                        selected.clear()
                        session.changed()
                    }
                    busy = false
                }
            },
        )
    }
    open?.let { tx -> TransactionSheet(tx, onDismiss = { open = null }, onChanged = { open = null; session.changed() }) }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary,
    containerColor = LedgerColors.Surface, labelColor = LedgerColors.TextSecondary,
)

@Composable
private fun DayHeader(date: String, group: List<Transaction>) {
    val sum = group.filter { it.status == "posted" && it.type != "transfer" }
        .fold(BigDecimal.ZERO) { acc, tx -> if (tx.isIncoming) acc + tx.amount else acc - tx.amount }
    val day = Fmt.date(date)
    val label = when (day) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        null -> date
        else -> day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ", " + Fmt.day(date, year = day.year != LocalDate.now().year)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label.uppercase(), modifier = Modifier.weight(1f))
        Num((if (sum < BigDecimal.ZERO) "−" else if (sum > BigDecimal.ZERO) "+" else "") + Fmt.money(sum.abs()),
            size = 12.sp, color = LedgerColors.TextMuted)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionRow(
    tx: Transaction,
    selected: Boolean = false,
    selecting: Boolean = false,
    accountName: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) LedgerColors.PrimarySoft else LedgerColors.Surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select")
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(selected, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = LedgerColors.Primary, checkmarkColor = LedgerColors.PrimaryInk))
            Spacer(Modifier.width(8.dp))
        } else {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(LedgerColors.category(tx.category).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center) {
                Text(tx.category.take(1), color = LedgerColors.category(tx.category), style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tx.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (tx.category == "Subscriptions") { Spacer(Modifier.width(6.dp)); Pill("Repeats") }
            }
            val meta = listOfNotNull(tx.category, accountName ?: if (tx.source == "cash") "Cash" else null,
                tx.status.takeIf { it != "posted" }?.let(::humanize)).joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (tx.type == "transfer") Num("↔" + Fmt.money(tx.amount), color = LedgerColors.TextSecondary)
        else Amount(tx.amount, tx.isIncoming)
    }
}

/** Details of one transaction: edit, delete, fix category, view or attach a receipt. */
@Composable
fun TransactionSheet(tx: Transaction, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf<String?>(tx.date) }
    var type by remember { mutableStateOf(tx.type) }
    var status by remember { mutableStateOf(tx.status) }
    var category by remember { mutableStateOf(tx.category) }
    var amount by remember { mutableStateOf(tx.amount.stripTrailingZeros().toPlainString()) }
    var description by remember { mutableStateOf(tx.description) }
    var accountId by remember { mutableStateOf(tx.account_id ?: "") }
    var notes by remember { mutableStateOf(tx.notes.orEmpty()) }
    var tags by remember { mutableStateOf(tx.tags.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var receipt by remember { mutableStateOf<ReceiptState>(ReceiptState.Unknown) }
    val pickReceipt = rememberReceiptPicker { bytes, mime ->
        scope.launch {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "receipt", bytes.toRequestBody(mime.toMediaType())).build()
            if (messenger.attempt { api.upload<kotlinx.serialization.json.JsonObject>("/transactions/${tx.id}/receipt", body) }) {
                messenger.show("Receipt attached")
                receipt = ReceiptState.Unknown
            }
        }
    }

    LedgerSheet(if (editing) "Edit transaction" else tx.title, onDismiss) {
        if (!editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(humanize(tx.type))
                    if (tx.type == "transfer") Num(Fmt.money(tx.amount), size = 28.sp) else Amount(tx.amount, tx.isIncoming, size = 28.sp)
                }
                Pill(humanize(tx.status), color = if (tx.status == "posted") LedgerColors.Positive else LedgerColors.Warning,
                    background = if (tx.status == "posted") LedgerColors.PositiveSoft else LedgerColors.WarningSoft)
            }
            Detail("Date", Fmt.day(tx.date, year = true))
            Detail("Category", tx.category)
            Detail("Description", tx.description)
            tx.merchant_normalized?.takeIf { it != tx.description }?.let { Detail("Merchant", it) }
            Detail("Account", session.accounts.firstOrNull { it.id == tx.account_id }?.name ?: "Not assigned")
            Detail("Source", humanize(tx.source))
            tx.running_balance?.let { Detail("Balance after", Fmt.money(it)) }
            tx.notes?.takeIf { it.isNotBlank() }?.let { Detail("Notes", it) }
            tx.tags?.takeIf { it.isNotBlank() }?.let { Detail("Tags", it) }
            tx.confidence?.let { Detail("Category confidence", "${(it * 100).toInt()}%") }

            when (val r = receipt) {
                ReceiptState.Unknown -> SecondaryButton("Show receipt", {
                    scope.launch {
                        receipt = ReceiptState.Loading
                        receipt = try {
                            val (bytes, _) = api.download("/transactions/${tx.id}/receipt")
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { ReceiptState.Image(it.asImageBitmap()) }
                                ?: ReceiptState.File
                        } catch (e: ApiException) {
                            if (e.status == 404) ReceiptState.None else { messenger.show(e.message ?: ""); ReceiptState.Unknown }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth())
                ReceiptState.Loading -> LoadingState(label = "Loading receipt")
                ReceiptState.None -> SecondaryButton("Attach a receipt", pickReceipt, modifier = Modifier.fillMaxWidth())
                ReceiptState.File -> Text("A PDF receipt is attached.", style = MaterialTheme.typography.bodySmall)
                is ReceiptState.Image -> {
                    Image(r.bitmap, "Receipt", contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(12.dp)))
                    LinkButton("Remove receipt", {
                        scope.launch {
                            if (messenger.attempt { api.delete("/transactions/${tx.id}/receipt") }) {
                                receipt = ReceiptState.None; messenger.show("Receipt removed")
                            }
                        }
                    }, color = LedgerColors.Negative)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Edit", { editing = true }, Modifier.weight(1f))
                SecondaryButton("Delete", { confirmDelete = true }, Modifier.weight(1f), color = LedgerColors.Negative)
            }
        } else {
            AmountField("Amount", amount, { amount = it })
            SelectField("Type", simpleOptions(TX_TYPES), type, { type = it })
            SelectField("Category", (session.allCategories() + tx.category).distinct().map { it to it }, category, { category = it })
            Field("Description", description, { description = it.take(500) })
            DateField("Date", date, { date = it ?: date })
            SelectField("Status", TX_STATUSES, status, { status = it })
            SelectField("Account", listOf("" to "No account") + session.accounts.map { it.id to it.name }, accountId, { accountId = it })
            Field("Notes", notes, { notes = it.take(5000) }, singleLine = false, minLines = 2)
            Field("Tags", tags, { tags = it.take(512) }, placeholder = "comma separated")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Save", busy = saving, modifier = Modifier.weight(1f), enabled = parseAmount(amount) != null && description.isNotBlank(), onClick = {
                    scope.launch {
                        saving = true
                        val ok = messenger.attempt {
                            // A category-only change goes through correct-category so Ledger learns the merchant.
                            val onlyCategory = category != tx.category && parseAmount(amount) == tx.amount.setScale(2) &&
                                type == tx.type && status == tx.status && description == tx.description && date == tx.date &&
                                accountId == (tx.account_id ?: "") && notes == tx.notes.orEmpty() && tags == tx.tags.orEmpty()
                            if (onlyCategory) {
                                api.postJson("/transactions/${tx.id}/correct-category", buildJsonObject { put("category", category) })
                            } else {
                                api.put<Transaction>("/transactions/${tx.id}", TransactionInput(
                                    date = date!!, type = type, status = status, category = category, amount = parseAmount(amount)!!,
                                    description = description.trim(), source = tx.source, source_ref = tx.source_ref,
                                    account_id = accountId.ifBlank { null }, tags = tags.ifBlank { null }, notes = notes.ifBlank { null },
                                ))
                            }
                        }
                        saving = false
                        if (ok) { messenger.show("Transaction updated"); onChanged() }
                    }
                })
                SecondaryButton("Cancel", { editing = false }, Modifier.weight(1f))
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete this transaction?", "It will be removed from your ledger and totals.", "Delete", destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                scope.launch {
                    if (messenger.attempt { api.delete("/transactions/${tx.id}") }) { messenger.show("Transaction deleted"); onChanged() }
                }
            })
    }
}

private sealed interface ReceiptState {
    data object Unknown : ReceiptState
    data object Loading : ReceiptState
    data object None : ReceiptState
    data object File : ReceiptState
    data class Image(val bitmap: androidx.compose.ui.graphics.ImageBitmap) : ReceiptState
}

@Composable
private fun Detail(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Label(label)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
