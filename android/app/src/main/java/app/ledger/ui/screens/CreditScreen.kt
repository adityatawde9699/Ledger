package app.ledger.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

private class CreditData(val health: JsonObject, val peers: JsonObject)

@Composable
private fun Period(o: JsonObject) {
    val count = o.i("transaction_count") ?: 0
    Text(if (count == 0) "No posted transactions yet"
        else "Based on $count posted transactions · ${Fmt.day(o.s("period_start"), true)} to ${Fmt.day(o.s("period_end"), true)}",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
fun CreditScreen() {
    val session = LocalSession.current
    val api = session.api
    val data = rememberResource(session.dataVersion) {
        coroutineScope {
            val h = async { api.json("/credit-health").obj()!! }
            val p = async { api.json("/benchmarks").obj()!! }
            CreditData(h.await(), p.await())
        }
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") { PageHeader("Your financial picture", "Facts from your ledger, without an invented credit score or peer rank.") }
        item("tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Cash flow", "Peer comparison").forEachIndexed { i, label ->
                    FilterChip(tab == i, { tab = i }, { Text(label) }, colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary))
                }
            }
        }
        resourceItems(data) { d ->
            if (tab == 0) {
                val s = d.health
                val currency = s.s("currency")
                item("notice") { Notice("Not a credit assessment. " + s.s("credit_reason").orEmpty(), Tone.Info) }
                if (s.s("status") == "currency_mismatch") {
                    item("mismatch") { Notice(s.a("warnings").strings().firstOrNull().orEmpty(), Tone.Warning) }
                    return@resourceItems
                }
                item("period") { Period(s) }
                item("figures") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Recorded income" to "income", "Net spending" to "expenses", "Recorded cash flow" to "net").forEach { (label, key) ->
                            StatTile(label, s.n(key)?.let { Fmt.money(it, currency) } ?: "Not available", Modifier.fillMaxWidth())
                        }
                    }
                }
                item("savings") {
                    LedgerCard {
                        val rate = s.d("savings_rate_pct")
                        Text("Savings rate: " + (rate?.let { "$it%" } ?: "Not enough income data"), style = MaterialTheme.typography.titleSmall)
                        Text(if (rate == null) "Add income transactions before interpreting this rate."
                            else "Calculated as recorded income minus net spending, divided by recorded income over the period above.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                val warnings = s.a("warnings").strings()
                if (warnings.isNotEmpty()) item("warnings") {
                    LedgerCard {
                        Text("Before relying on this picture", style = MaterialTheme.typography.titleSmall)
                        warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
                s.o("credit_readiness")?.takeIf { it.s("status") != "unavailable" }?.let { r ->
                    item("credit") {
                        LedgerCard {
                            Text("Recorded credit-account readiness", style = MaterialTheme.typography.titleSmall)
                            Text(r.s("reason").orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                            r.a("accounts").objects().forEach { a ->
                                Divider()
                                Text("${a.s("name")} · Owed ${Fmt.money(a.n("balance_owed"), currency)}" +
                                    (a.d("utilization_pct")?.let { " · Utilization $it%" } ?: " · Utilization unavailable"),
                                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                            }
                            r.a("warnings").strings().forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                            Text("This is a record of the details you entered, not a lender or bureau assessment.", style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            } else {
                val p = d.peers
                item("peer-note") {
                    LedgerCard {
                        Text("Peer ranking unavailable", style = MaterialTheme.typography.titleSmall)
                        Text(p.s("reason").orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                p.n("total_spending")?.let { total ->
                    item("spend") {
                        LedgerCard {
                            Text("Your recorded spending", style = MaterialTheme.typography.titleMedium)
                            Period(p)
                            Num(Fmt.money(total, p.s("currency")), size = 24.sp, modifier = Modifier.padding(vertical = 10.dp))
                            val cats = p.a("categories").objects()
                            if (cats.isEmpty()) Text("No expenses recorded yet. Add or import transactions to see your category breakdown.", style = MaterialTheme.typography.bodySmall)
                            cats.forEach { c -> Divider(); KeyValue(c.s("category").orEmpty(), Fmt.money(c.n("your_spend"), p.s("currency"))) }
                        }
                    }
                }
            }
        }
    }
}
