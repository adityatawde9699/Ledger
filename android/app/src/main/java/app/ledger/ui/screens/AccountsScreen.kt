package app.ledger.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.core.*
import app.ledger.ui.LocalSession
import app.ledger.ui.components.*
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val ACCOUNT_TYPE_LABELS = listOf("savings" to "Savings", "current" to "Current", "credit" to "Credit card", "wallet" to "Wallet", "cash" to "Cash")

private fun accountIcon(type: String) = when (type) {
    "credit" -> Icons.Outlined.CreditCard
    "savings" -> Icons.Outlined.Savings
    "current" -> Icons.Outlined.AccountBalance
    else -> Icons.Outlined.AccountBalanceWallet
}

@Composable
fun AccountsScreen() {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val data = rememberResource(session.dataVersion) { api.get<List<Account>>("/accounts") }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Account?>(null) }
    var reconciling by remember { mutableStateOf<Account?>(null) }
    var deleting by remember { mutableStateOf<Account?>(null) }
    val ledgerCurrency = session.profile?.currency_preference ?: "INR"

    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") {
            PageHeader("Accounts", "Bank accounts, wallets and cards") {
                IconButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, "Add account", tint = LedgerColors.Primary) }
            }
        }
        resourceItems(data) { accounts ->
            val mixed = accounts.map { it.currency }.toSet().size > 1
            val mismatch = accounts.any { it.currency != ledgerCurrency }
            item("hero") {
                LedgerCard {
                    Label(if (mixed) "Balances in different currencies" else "Total balance across all accounts")
                    Spacer(Modifier.height(6.dp))
                    Num(if (mixed) "No combined total" else Fmt.money(accounts.fold(BigDecimal.ZERO) { a, x -> a + x.balance }, accounts.firstOrNull()?.currency ?: ledgerCurrency), size = 30.sp)
                    Text(if (mixed) "Review each account below; Ledger does not convert currencies." else "${accounts.size} active account${if (accounts.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (mismatch) item("mismatch") {
                Notice("Some account currencies differ from your Ledger setting ($ledgerCurrency). Analysis is paused because Ledger cannot convert their amounts. Review these accounts and the currency setting in Profile.", Tone.Warning)
            }
            if (accounts.isEmpty()) item("empty") {
                EmptyState("No accounts yet", "Add the bank accounts, cards and wallets you use so balances and safe-to-spend can be worked out.",
                    actionLabel = "Add account", onAction = { adding = true })
            }
            items(accounts, key = { it.id }) { account -> AccountCard(account, onEdit = { editing = account }, onReconcile = { reconciling = account }, onDelete = { deleting = account }) }
        }
    }

    if (adding || editing != null) AccountForm(editing, ledgerCurrency, onDismiss = { adding = false; editing = null }) { input ->
        scope.launch {
            val target = editing
            if (messenger.attempt { if (target != null) api.put<Account>("/accounts/${target.id}", input) else api.post<Account>("/accounts", input) }) {
                messenger.show(if (target != null) "Account updated" else "Account added")
                adding = false; editing = null
                session.refreshAccounts(); session.changed()
            }
        }
    }
    reconciling?.let { account ->
        var observed by remember(account.id) { mutableStateOf("") }
        var note by remember(account.id) { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        LedgerSheet("Reconcile ${account.name}", onDismiss = { reconciling = null }) {
            Text("Enter the balance your bank or card shows right now. Ledger records the difference and resets this account's balance to it.",
                style = MaterialTheme.typography.bodySmall)
            KeyValue("Ledger balance", Fmt.money(account.balance, account.currency))
            AmountField("Observed balance (${account.currency})", observed, { observed = it })
            Field("Note (optional)", note, { note = it.take(500) })
            PrimaryButton("Reconcile", busy = busy, enabled = parseAmount(observed) != null, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    busy = true
                    try {
                        val result = api.postJson("/accounts/${account.id}/reconcile", kotlinx.serialization.json.buildJsonObject {
                            put("observed_balance", kotlinx.serialization.json.JsonPrimitive(parseAmount(observed)!!.toPlainString()))
                            put("note", kotlinx.serialization.json.JsonPrimitive(note.trim().ifBlank { null }))
                        }).obj()
                        val diff = result.n("difference").orZero()
                        messenger.show(if (diff.signum() == 0) "Account reconciled" else "Balance updated · difference ${Fmt.money(diff, account.currency)}")
                        reconciling = null
                        session.refreshAccounts(); session.changed()
                    } catch (e: Exception) { messenger.show(e.message ?: "Couldn't reconcile") }
                    busy = false
                }
            })
        }
    }
    deleting?.let { account ->
        ConfirmDialog("Remove ${account.name}?", "The account is removed. Its transactions stay in your ledger without an account.", "Remove",
            destructive = true, onDismiss = { deleting = null },
            onConfirm = { scope.launch { if (messenger.attempt { api.delete("/accounts/${account.id}") }) { messenger.show("Account removed"); session.refreshAccounts(); session.changed() } } })
    }
}

@Composable
private fun AccountCard(account: Account, onEdit: () -> Unit, onReconcile: () -> Unit, onDelete: () -> Unit) {
    LedgerCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(accountIcon(account.account_type), null, tint = LedgerColors.TextSecondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(ACCOUNT_TYPE_LABELS.firstOrNull { it.first == account.account_type }?.second, account.institution?.ifBlank { null }, account.currency).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
            }
            Num(Fmt.money(account.balance, account.currency), size = 16.sp, color = if (account.balance < BigDecimal.ZERO) LedgerColors.Negative else LedgerColors.Text)
        }
        if (account.account_type == "credit" && account.credit_limit != null && account.credit_limit > BigDecimal.ZERO) {
            val used = account.balance.abs()
            val pct = (used.toDouble() / account.credit_limit.toDouble()).toFloat()
            Spacer(Modifier.height(10.dp))
            ProgressLine(pct.coerceIn(0f, 1f), color = if (pct > 0.3f) LedgerColors.Warning else LedgerColors.Positive)
            Text("${(pct * 100).toInt()}% of ${Fmt.money(account.credit_limit, account.currency)} limit used" +
                (account.minimum_payment?.let { " · minimum ${Fmt.money(it, account.currency)}" } ?: "") +
                (account.payment_due_date?.let { " · due ${Fmt.day(it)}" } ?: ""), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(account.last_reconciled_at?.let { "Reconciled ${Fmt.day(it, year = true)}" } ?: "Not reconciled yet",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            LinkButton("Reconcile", onReconcile)
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Remove ${account.name}", tint = LedgerColors.TextMuted) }
        }
    }
}

@Composable
private fun AccountForm(account: Account?, ledgerCurrency: String, onDismiss: () -> Unit, onSave: (AccountInput) -> Unit) {
    var name by remember { mutableStateOf(account?.name ?: "") }
    var type by remember { mutableStateOf(account?.account_type ?: "savings") }
    var institution by remember { mutableStateOf(account?.institution ?: "") }
    var balance by remember { mutableStateOf(account?.balance?.stripTrailingZeros()?.toPlainString() ?: "") }
    var limit by remember { mutableStateOf(account?.credit_limit?.stripTrailingZeros()?.toPlainString() ?: "") }
    var minimum by remember { mutableStateOf(account?.minimum_payment?.stripTrailingZeros()?.toPlainString() ?: "") }
    var due by remember { mutableStateOf(account?.payment_due_date) }
    val currency = account?.currency ?: ledgerCurrency
    LedgerSheet(if (account != null) "Edit account" else "Add account", onDismiss) {
        Field("Account name", name, { name = it.take(100) }, placeholder = "e.g. HDFC Savings")
        SelectField("Type", ACCOUNT_TYPE_LABELS, type, { type = it })
        Field("Institution", institution, { institution = it.take(100) })
        AmountField("Current balance ($currency)", balance, { balance = it })
        if (type == "credit") {
            AmountField("Credit limit ($currency)", limit, { limit = it })
            AmountField("Minimum payment ($currency)", minimum, { minimum = it })
            DateField("Next payment due", due, { due = it }, clearable = true)
        }
        PrimaryButton(if (account != null) "Save changes" else "Add account", modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank() && (balance.isBlank() || parseAmount(balance) != null), onClick = {
                onSave(AccountInput(
                    name = name.trim(), account_type = type, institution = institution.trim().ifBlank { null },
                    balance = parseAmount(balance) ?: BigDecimal.ZERO, currency = currency,
                    credit_limit = if (type == "credit") parseAmount(limit) else null,
                    minimum_payment = if (type == "credit") parseAmount(minimum) else null,
                    payment_due_date = if (type == "credit") due else null,
                ))
            })
    }
}
