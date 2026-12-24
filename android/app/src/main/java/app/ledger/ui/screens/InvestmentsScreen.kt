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
import kotlinx.serialization.json.JsonObject

private val PORTFOLIO_TYPES = listOf("stocks" to "Stocks", "mutual_funds" to "Mutual funds", "crypto" to "Crypto", "fixed_deposit" to "Fixed deposit", "gold" to "Gold")
private val ASSET_TYPES = listOf("equity" to "Equity", "etf" to "ETF", "mf" to "Mutual fund", "crypto" to "Crypto", "fd" to "FD", "gold" to "Gold")

private class InvestData(val portfolios: List<Portfolio>, val summary: JsonObject?, val analytics: JsonObject?)

@Composable
fun InvestmentsScreen() {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val data = rememberResource(session.dataVersion) {
        coroutineScope {
            val p = async { api.get<List<Portfolio>>("/portfolios") }
            val s = async { api.json("/portfolios/summary").obj() }
            val a = async { runCatching { api.json("/portfolios/analytics").obj() }.getOrNull() }
            InvestData(p.await(), s.await(), a.await())
        }
    }
    var creating by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Portfolio?>(null) }

    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") {
            PageHeader("Investments", "Portfolios, holdings and returns") {
                IconButton(onClick = { creating = true }) { Icon(Icons.Outlined.Add, "New portfolio", tint = LedgerColors.Primary) }
            }
        }
        resourceItems(data) { d ->
            d.summary?.let { s ->
                item("summary") {
                    LedgerCard {
                        Label("Total invested")
                        Num(Fmt.money(s.n("total_invested")), size = 30.sp)
                        val pnl = s.n("total_pnl").orZero()
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) { Label("Current value"); Num(Fmt.money(s.n("total_current")), size = 16.sp) }
                            Column(Modifier.weight(1f)) {
                                Label("Profit / loss")
                                Num((if (pnl >= BigDecimal.ZERO) "+" else "−") + Fmt.money(pnl.abs()) + " (" + Fmt.percent(s.d("total_pnl_pct"), 1) + ")",
                                    size = 16.sp, color = if (pnl >= BigDecimal.ZERO) LedgerColors.Positive else LedgerColors.Negative)
                            }
                        }
                        Text("${s.i("portfolio_count") ?: 0} portfolio${if (s.i("portfolio_count") == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            d.analytics?.takeIf { it.a("allocation").isNotEmpty() }?.let { a ->
                item("analytics") {
                    LedgerCard {
                        SectionHeader("Portfolio analytics")
                        val slices = a.a("allocation").objects().mapIndexed { i, o ->
                            humanize(o.s("asset_type") ?: "other").let { label -> Slice(label, (o.d("value") ?: 0.0).toFloat(), LedgerColors.palette(label)) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Donut(slices, "Value", Fmt.compact(d.summary.n("total_current")), size = 120.dp)
                            Spacer(Modifier.width(16.dp))
                            Column { slices.forEachIndexed { i, s -> LegendDot(s.color, s.label + " · " + Fmt.percent(a.a("allocation").objects()[i].d("pct"), 0)) } }
                        }
                        a.d("total_return_pct")?.let { KeyValue("Total return", Fmt.percent(it, 1)) }
                        a.d("xirr")?.let { KeyValue("XIRR", Fmt.percent(it, 1)) }
                        a.d("sharpe_ratio")?.let { KeyValue("Sharpe ratio", String.format("%.2f", it)) }
                        a.d("max_drawdown_pct")?.let { KeyValue("Max drawdown", Fmt.percent(it, 1)) }
                        a.o("best_performer")?.let { KeyValue("Best performer", "${it.s("symbol")} · ${Fmt.percent(it.d("return_pct"), 1)}", valueColor = LedgerColors.Positive) }
                        a.o("worst_performer")?.let { KeyValue("Worst performer", "${it.s("symbol")} · ${Fmt.percent(it.d("return_pct"), 1)}", valueColor = LedgerColors.Negative) }
                        a.o("valuation_quality")?.let { q ->
                            if ((q.i("stale_holding_count") ?: 0) > 0) Notice("${q.i("stale_holding_count")} of ${q.i("holding_count")} holdings have prices you entered by hand and may be out of date.", Tone.Info)
                            q.a("warnings").strings().forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
            if (d.portfolios.isEmpty()) item("empty") {
                EmptyState("No portfolios yet", "Create a portfolio for your stocks, mutual funds, crypto, deposits or gold, then add holdings to it.",
                    actionLabel = "New portfolio", onAction = { creating = true })
            }
            items(d.portfolios, key = { it.id }) { p ->
                LedgerCard(onClick = { open = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ShowChart, null, tint = LedgerColors.TextSecondary); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text(PORTFOLIO_TYPES.firstOrNull { it.first == p.portfolio_type }?.second ?: humanize(p.portfolio_type), style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = LedgerColors.TextMuted)
                    }
                }
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("stocks") }
        LedgerSheet("New portfolio", onDismiss = { creating = false }) {
            Field("Name", name, { name = it.take(100) }, placeholder = "e.g. Long-term equity")
            SelectField("Type", PORTFOLIO_TYPES, type, { type = it })
            PrimaryButton("Create portfolio", {
                scope.launch {
                    if (messenger.attempt { api.post<Portfolio>("/portfolios", PortfolioInput(name.trim(), type)) }) { messenger.show("Portfolio created"); creating = false; data.reload() }
                }
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
    open?.let { p -> PortfolioSheet(p, onDismiss = { open = null }, onChanged = { data.reload() }, onDeleted = { open = null; data.reload() }) }
}

@Composable
private fun PortfolioSheet(portfolio: Portfolio, onDismiss: () -> Unit, onChanged: () -> Unit, onDeleted: () -> Unit) {
    val api = LocalSession.current.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val holdings = rememberResource(portfolio.id) { api.get<List<Holding>>("/portfolios/${portfolio.id}/holdings") }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LedgerSheet(portfolio.name, onDismiss) {
        when (val s = holdings.state) {
            is Load.Loading -> LoadingState()
            is Load.Failed -> ErrorState(s.message, holdings::reload)
            is Load.Ready -> {
                if (s.value.isEmpty()) Text("No holdings yet. Add what you own and its buy price; update the current price when it changes.", style = MaterialTheme.typography.bodySmall)
                s.value.forEach { h ->
                    val invested = h.quantity * h.buy_price
                    val current = h.quantity * h.current_price
                    val pnl = current - invested
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${h.symbol} · ${h.name}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${h.quantity.stripTrailingZeros().toPlainString()} × ${Fmt.money(h.buy_price)} → ${Fmt.money(h.current_price)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Num(Fmt.money(current))
                            Num((if (pnl >= BigDecimal.ZERO) "+" else "−") + Fmt.money(pnl.abs()), size = 12.sp,
                                color = if (pnl >= BigDecimal.ZERO) LedgerColors.Positive else LedgerColors.Negative)
                        }
                        IconButton(onClick = {
                            scope.launch { if (messenger.attempt { api.delete("/holdings/${h.id}") }) { messenger.show("Holding removed"); holdings.reload(); onChanged() } }
                        }) { Icon(Icons.Outlined.Delete, "Remove ${h.symbol}", tint = LedgerColors.TextMuted) }
                    }
                }
            }
        }
        if (adding) {
            var symbol by remember { mutableStateOf("") }
            var name by remember { mutableStateOf("") }
            var qty by remember { mutableStateOf("") }
            var buy by remember { mutableStateOf("") }
            var price by remember { mutableStateOf("") }
            var asset by remember { mutableStateOf("equity") }
            var date by remember { mutableStateOf<String?>(null) }
            SectionHeader("Add holding")
            Field("Symbol", symbol, { symbol = it.uppercase().take(30) })
            Field("Name", name, { name = it.take(120) })
            SelectField("Asset type", ASSET_TYPES, asset, { asset = it })
            AmountField("Quantity", qty, { qty = it })
            AmountField("Buy price", buy, { buy = it })
            AmountField("Current price", price, { price = it })
            DateField("Purchase date (optional)", date, { date = it }, clearable = true)
            PrimaryButton("Add holding", {
                scope.launch {
                    val input = HoldingInput(symbol.trim(), name.trim().ifBlank { symbol.trim() }, parseAmount(qty)!!, parseAmount(buy)!!,
                        parseAmount(price) ?: BigDecimal.ZERO, asset, date)
                    if (messenger.attempt { api.post<Holding>("/portfolios/${portfolio.id}/holdings", input) }) {
                        messenger.show("Holding added"); adding = false; holdings.reload(); onChanged()
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = symbol.isNotBlank() && parseAmount(qty) != null && parseAmount(buy) != null)
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Add holding", { adding = true }, Modifier.weight(1f))
            SecondaryButton("Delete portfolio", { confirmDelete = true }, Modifier.weight(1f), color = LedgerColors.Negative)
        }
    }
    if (confirmDelete) ConfirmDialog("Delete ${portfolio.name}?", "The portfolio and all its holdings will be removed.", "Delete", destructive = true,
        onDismiss = { confirmDelete = false },
        onConfirm = { scope.launch { if (messenger.attempt { api.delete("/portfolios/${portfolio.id}") }) { messenger.show("Portfolio deleted"); onDeleted() } } })
}
