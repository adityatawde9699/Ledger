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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.horizontalScroll
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import app.ledger.ui.Screen

private class AnalyticsData(
    val summary: JsonObject, val anomalies: List<JsonObject>, val forecast: JsonObject?,
    val runway: JsonObject?, val leakage: JsonObject?, val comparison: JsonObject?,
)

private val SCENARIOS = listOf(
    "category_reduction" to "Reduce a category", "purchase" to "Plan a one-time purchase",
    "income_shock" to "Model an income change", "savings_target" to "Reach a savings target",
)

private fun signed(v: BigDecimal?) = (if ((v ?: BigDecimal.ZERO) >= BigDecimal.ZERO) "+" else "−") + Fmt.money(v?.abs())

@Composable
fun AnalyticsScreen(onNavigate: (Screen) -> Unit) {
    val session = LocalSession.current
    val api = session.api
    var range by rememberSaveable { mutableStateOf("this_month") }
    var mode by rememberSaveable { mutableStateOf("mom") }
    val data = rememberResource(range, mode, session.dataVersion) {
        coroutineScope {
            val s = async { api.json("/summary?range=$range").obj()!! }
            val a = async { runCatching { api.json("/analytics/anomalies?range=$range").arr().objects() }.getOrDefault(emptyList()) }
            val f = async { runCatching { api.json("/analytics/forecast").obj() }.getOrNull() }
            val r = async { runCatching { api.json("/analytics/runway?horizon_months=3").obj() }.getOrNull() }
            val l = async { runCatching { api.json("/analytics/leakage").obj() }.getOrNull() }
            val c = async { runCatching { api.json("/analytics/compare?comparison=$mode").obj() }.getOrNull() }
            AnalyticsData(s.await(), a.await(), f.await(), r.await(), l.await(), c.await())
        }
    }
    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") { PageHeader("Analytics", "Spending patterns, forecasts and unusual activity") }
        item("range") {
            Row(Modifier.horizontalScroll((androidx.compose.foundation.rememberScrollState())), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TIME_RANGES.forEach { (id, label) ->
                    FilterChip(range == id, { range = id }, { Text(label) }, colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary))
                }
            }
        }
        resourceItems(data) { d ->
            val summary = d.summary
            if ((summary.o("data_quality").i("currency_mismatch_count") ?: 0) > 0) {
                item("mismatch") {
                    Notice("Analytics are paused because some accounts use a different currency from your Ledger setting.", Tone.Warning) {
                        LinkButton("Review accounts", { onNavigate(Screen.Accounts) })
                    }
                }
                return@resourceItems
            }
            item("compare") { ComparisonCard(d.comparison, mode) { mode = it } }
            summary.o("analysis").o("fixed_flexible")?.let { ff -> item("ff") { FixedFlexible(ff) } }
            item("runway") { RunwayCard(d.runway) }
            item("leakage") { LeakageCard(d.leakage) }
            item("scenario") { ScenarioCard(summary) }
            item("cashflow") { CashFlowCard(summary) }
            item("mom") { MonthTable(summary) }
            item("categories") { CategoryCard(summary) { cat -> onNavigate(Screen.Transactions) } }
            d.forecast?.let { f -> item("forecast") { ForecastCard(f, summary) } }
            item("anomalies") {
                if (d.anomalies.isEmpty()) LedgerCard {
                    Text("Unusual activity", style = MaterialTheme.typography.titleSmall)
                    Text("Nothing unusual in this period.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                } else AnomalyList(d.anomalies)
            }
        }
    }
}

@Composable
private fun ComparisonCard(c: JsonObject?, mode: String, onMode: (String) -> Unit) {
    LedgerCard {
        Text(if (mode == "yoy") "This month vs same month last year" else "This month vs previous month", style = MaterialTheme.typography.titleSmall)
        val ready = c?.s("status") == "ready"
        Text(if (ready) "${Fmt.range(c.o("current").o("period").s("start"), c.o("current").o("period").s("end"))} compared with ${Fmt.range(c.o("previous").o("period").s("start"), c.o("previous").o("period").s("end"))}"
            else c.o("data_quality").a("warnings").strings().joinToString(" · ").ifBlank { "Not enough history for a trustworthy comparison." },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        SelectField("Comparison period", listOf("mom" to "Month over month", "yoy" to "Year over year"), mode, onMode)
        if (ready) {
            val ch = c.o("changes")
            listOf(Triple("Spending change", "expenses", LedgerColors.Negative), Triple("Income change", "income", LedgerColors.Positive),
                Triple("Net cash-flow change", "net", LedgerColors.Info)).forEach { (label, key, color) ->
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Num(signed(ch.n(key)), size = 16.sp, color = color)
                        Text(ch.d("${key}_percent")?.let { (if (it >= 0) "+" else "") + "$it%" } ?: "No prior baseline", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        } else Text("Add transactions across two comparable periods to unlock trend analysis.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun FixedFlexible(ff: JsonObject) {
    LedgerCard {
        Text("Committed vs flexible spending", style = MaterialTheme.typography.titleSmall)
        Text("Only confirmed recurring rules count as committed; unmatched transactions stay flexible.", style = MaterialTheme.typography.bodySmall)
        if (ff.s("status") == "insufficient_data") {
            Text(ff.o("data_quality").a("warnings").strings().joinToString(" "), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        } else {
            Row(Modifier.padding(top = 10.dp)) {
                Column(Modifier.weight(1f)) { Label("Committed"); Num(Fmt.money(ff.n("fixed_amount")), size = 18.sp, color = LedgerColors.Warning) }
                Column(Modifier.weight(1f)) { Label("Flexible"); Num(Fmt.money(ff.n("flexible_amount")), size = 18.sp, color = LedgerColors.Info) }
            }
            val n = ff.i("confirmed_rule_count") ?: 0
            Text("$n confirmed obligation rule${if (n == 1) "" else "s"}; amounts link back to posted transaction evidence.",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun RunwayCard(r: JsonObject?) {
    LedgerCard {
        Text("Cash-flow runway", style = MaterialTheme.typography.titleSmall)
        Text("A deterministic projection from reconciled cash, posted spending, and confirmed obligations.", style = MaterialTheme.typography.bodySmall)
        val warnings = r.o("data_quality").a("warnings").strings()
        if (r?.s("status") != "ready") {
            Text(warnings.joinToString(" ").ifBlank { "Reconcile a cash account and add posted history before relying on runway." },
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            return@LedgerCard
        }
        KeyValue("Starting reconciled cash", Fmt.money(r.n("starting_cash")))
        KeyValue("Monthly obligations", Fmt.money(r.n("fixed_monthly_obligations")), valueColor = LedgerColors.Warning)
        KeyValue("Monthly flexible spend", Fmt.money(r.n("flexible_monthly_spend")), valueColor = LedgerColors.Info)
        val inc = r.o("income_assumption")
        Text("Income assumption: ${Fmt.money(inc.n("low"))}–${Fmt.money(inc.n("high"))} per month. ${inc.s("method").orEmpty()}. Future income is not guaranteed.",
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        if (warnings.isNotEmpty()) Text(warnings.joinToString(" "), style = MaterialTheme.typography.labelSmall, color = LedgerColors.Warning)
    }
}

@Composable
private fun LeakageCard(l: JsonObject?) {
    LedgerCard {
        Text("Review possible leakage", style = MaterialTheme.typography.titleSmall)
        Text("Candidates from your own transaction and confirmed recurring-payment history.", style = MaterialTheme.typography.bodySmall)
        val items = l.a("items").objects()
        when {
            l?.s("status") != "ready" -> Text(l.o("data_quality").a("warnings").strings().joinToString(" ").ifBlank { "Add posted history before checking for possible leakage." },
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            items.isEmpty() -> Text("Nothing notable in the available history. Ledger will show candidates only when evidence supports a review.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            else -> items.take(5).forEach { item ->
                Divider(Modifier.padding(top = 10.dp))
                Text(item.s("claim").orEmpty(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Text("${item.s("recommended_action").orEmpty()} Confidence: ${item.s("confidence").orEmpty()}.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ScenarioCard(summary: JsonObject) {
    val session = LocalSession.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf("category_reduction") }
    var category by remember { mutableStateOf("Dining") }
    var reduction by remember { mutableStateOf("20") }
    var incomeChange by remember { mutableStateOf("0") }
    var oneTime by remember { mutableStateOf("0") }
    var target by remember { mutableStateOf("0") }
    var horizon by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<JsonObject?>(null) }
    val cats = (session.expenseCategories() + (summary.o("by_category")?.keys ?: emptySet())).distinct()
    LedgerCard {
        Text("Scenario planner", style = MaterialTheme.typography.titleSmall)
        Text("See the monthly effect of a change using your last 90 days of transactions. No AI estimates.", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectField("Scenario type", SCENARIOS, type, { type = it })
            SelectField("Category to reduce", cats.map { it to it }, category, { category = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Reduction (%)", reduction, { reduction = it.filter { c -> c.isDigit() }.take(3) }, Modifier.weight(1f), keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
                Field("Income change (%)", incomeChange, { incomeChange = it.filter { c -> c.isDigit() || c == '-' }.take(4) }, Modifier.weight(1f), keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            }
            AmountField("One-time expense", oneTime, { oneTime = it })
            if (type == "savings_target") AmountField("Savings target", target, { target = it })
            SelectField("Over", listOf(1, 3, 6, 12).map { "$it" to "$it month${if (it > 1) "s" else ""}" }, horizon, { horizon = it })
            PrimaryButton("Calculate scenario", busy = busy, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    busy = true
                    try {
                        result = session.api.postJson("/analytics/scenario", buildJsonObject {
                            put("scenario_type", type); put("category", category)
                            put("reduction_pct", reduction.toDoubleOrNull() ?: 0.0)
                            put("income_change_pct", incomeChange.toDoubleOrNull() ?: 0.0)
                            put("one_time_expense", (parseAmount(oneTime) ?: BigDecimal.ZERO).toDouble())
                            put("target_amount", (parseAmount(target) ?: BigDecimal.ZERO).toDouble())
                            put("horizon_months", horizon.toIntOrNull() ?: 1)
                        }).obj()
                    } catch (e: Exception) { messenger.show(e.message ?: "Couldn't calculate") }
                    busy = false
                }
            })
        }
        result?.let { s ->
            Divider(Modifier.padding(vertical = 12.dp))
            Text("Based on ${s.i("transaction_count") ?: 0} transactions from ${s.s("period_start") ?: "no recorded history"} to ${s.s("period_end") ?: "today"}.",
                style = MaterialTheme.typography.labelSmall)
            val projected = s.n("projected_monthly_net").orZero()
            val horizonChange = s.n("horizon_net_change").orZero()
            val improvement = s.n("monthly_savings").orZero() + (s.n("projected_monthly_income").orZero() - s.n("baseline_monthly_income").orZero())
            KeyValue("Current monthly net", Fmt.money(s.n("baseline_monthly_net")))
            KeyValue("Projected monthly net", Fmt.money(projected), valueColor = if (projected >= BigDecimal.ZERO) LedgerColors.Positive else LedgerColors.Negative)
            KeyValue("Monthly improvement", Fmt.money(improvement), valueColor = LedgerColors.Info)
            KeyValue("${s.i("horizon_months") ?: 1}-month net change", Fmt.money(horizonChange), valueColor = if (horizonChange >= BigDecimal.ZERO) LedgerColors.Positive else LedgerColors.Negative)
            Text("Category baseline: ${Fmt.money(s.n("category_monthly_spend"))}/month · First month after one-time expense: ${Fmt.money(s.n("first_month_net_after_one_time"))} · Observed coverage: ${s.o("data_quality").s("coverage") ?: "unknown"}." +
                if (s.s("scenario_type") == "savings_target") " Required monthly saving: ${Fmt.money(s.n("required_monthly_saving"))} · Target ${if (s.b("target_feasible") == true) "appears feasible" else "needs a larger margin"} based on observed history." else "",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun MonthTable(summary: JsonObject) {
    val byMonth = summary.o("by_month") ?: return
    val months = byMonth.keys.sorted()
    if (months.size < 2) return
    LedgerCard {
        Text("Month over month", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.padding(top = 10.dp)) {
            Label("Month", Modifier.weight(1f)); Label("Spending", Modifier.weight(1.2f)); Label("Change", Modifier.weight(0.8f)); Label("Income", Modifier.weight(1.2f))
        }
        months.zipWithNext().reversed().take(12).forEach { (prev, cur) ->
            val c = byMonth.o(cur); val p = byMonth.o(prev)
            val ce = c.d("expenses") ?: 0.0; val pe = p.d("expenses") ?: 0.0
            val delta = if (pe > 0) (ce - pe) / pe * 100 else 0.0
            Divider()
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.month(cur, year = true), style = MaterialTheme.typography.bodySmall, color = LedgerColors.Text, modifier = Modifier.weight(1f))
                Num(Fmt.compact(c.n("expenses")), Modifier.weight(1.2f))
                Num((if (delta >= 0) "+" else "") + "${delta.toInt()}%", Modifier.weight(0.8f), color = if (delta > 0) LedgerColors.Negative else LedgerColors.Positive)
                Num(Fmt.compact(c.n("income")), Modifier.weight(1.2f), color = LedgerColors.Positive)
            }
        }
    }
}

@Composable
private fun AnomalyList(anomalies: List<JsonObject>) {
    LedgerCard {
        Text("Unusual activity", style = MaterialTheme.typography.titleSmall)
        anomalies.take(20).forEach { a ->
            Divider(Modifier.padding(top = 10.dp))
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(a.s("message").orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    Text(listOfNotNull(a.s("category"), Fmt.day(a.s("date")), a.o("expected_range")?.let { "usual ${Fmt.money(it.n("min"))}–${Fmt.money(it.n("max"))}" })
                        .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    a.s("recommended_action")?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                }
                Pill(humanize(a.s("severity") ?: "info"), color = if (a.s("severity") == "high") LedgerColors.Negative else LedgerColors.Warning)
            }
            a.s("id")?.let { FeedbackButtons(it, listOf("helpful" to "Useful", "inaccurate" to "Not accurate")) }
        }
    }
}
