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

private class BudgetData(val budgets: List<Budget>, val summary: kotlinx.serialization.json.JsonObject)

@Composable
fun BudgetsScreen() {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val data = rememberResource(session.dataVersion) {
        coroutineScope {
            val b = async { api.get<List<Budget>>("/budgets") }
            val s = async { api.json("/summary?range=this_month").obj()!! }
            BudgetData(b.await(), s.await())
        }
    }
    val draft = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(data.value) {
        data.value?.let { d -> draft.clear(); d.budgets.forEach { draft[it.category] = it.monthly_limit.stripTrailingZeros().toPlainString() } }
    }
    var saving by remember { mutableStateOf(false) }
    var suggesting by remember { mutableStateOf(false) }

    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") { PageHeader("Budgets", "Monthly limits per category, with this month's pace against each") }
        resourceItems(data) { d ->
            if ((d.summary.o("data_quality").i("currency_mismatch_count") ?: 0) > 0) {
                item("mismatch") { Notice("Budgets are paused because some accounts use a different currency from your Ledger setting. Review Accounts or Profile.", Tone.Warning) }
                return@resourceItems
            }
            val byCategory = d.summary.o("by_category")
            val cats = (session.expenseCategories() + d.budgets.map { it.category } + (byCategory?.keys ?: emptySet())).distinct().sorted()
            fun spent(c: String) = byCategory.n(c).orZero()
            fun limit(c: String) = parseAmount(draft[c].orEmpty()) ?: BigDecimal.ZERO
            val totalBudgeted = cats.fold(BigDecimal.ZERO) { a, c -> a + limit(c) }
            val totalSpent = cats.fold(BigDecimal.ZERO) { a, c -> a + spent(c) }
            val over = cats.count { limit(it) > BigDecimal.ZERO && spent(it) > limit(it) }
            item("actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(if (suggesting) "Suggesting…" else "Suggest budgets", {
                        scope.launch {
                            suggesting = true
                            if (messenger.attempt {
                                    val suggestions = api.json("/budgets/suggestions")
                                    if (suggestions.arr().isEmpty()) throw ApiException(400, "Not enough spending history to suggest budgets yet.")
                                    api.put<List<Budget>>("/budgets", suggestions)
                                }) { messenger.show("Suggested budgets applied"); data.reload() }
                            suggesting = false
                        }
                    }, Modifier.weight(1f), enabled = !suggesting)
                    PrimaryButton("Save budgets", {
                        scope.launch {
                            saving = true
                            val payload = cats.map { BudgetInput(it, limit(it), "manual") }
                            if (messenger.attempt { api.put<List<Budget>>("/budgets", payload) }) { messenger.show("Budgets saved"); session.changed() }
                            saving = false
                        }
                    }, Modifier.weight(1f), busy = saving)
                }
            }
            item("note") {
                Text("Pace projections extend spending so far this month across the full month. They are estimates, not a forecast of bills or account balance.",
                    style = MaterialTheme.typography.labelSmall)
            }
            item("summary") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Budgeted", Fmt.money(totalBudgeted), Modifier.weight(1f))
                    StatTile("Spent", Fmt.money(totalSpent), Modifier.weight(1f),
                        tone = if (totalBudgeted > BigDecimal.ZERO && totalSpent > totalBudgeted) LedgerColors.Negative else LedgerColors.Text)
                    StatTile("Over", over.toString(), Modifier.weight(0.7f), tone = if (over > 0) LedgerColors.Negative else LedgerColors.Text)
                }
            }
            items(cats, key = { "b-$it" }) { cat -> BudgetCard(cat, spent(cat), draft[cat].orEmpty()) { draft[cat] = it } }
        }
    }
}

@Composable
private fun BudgetCard(category: String, spent: BigDecimal, limitText: String, onLimit: (String) -> Unit) {
    val budget = parseAmount(limitText) ?: BigDecimal.ZERO
    val today = LocalDate.now()
    val day = today.dayOfMonth
    val daysInMonth = today.lengthOfMonth()
    val projected = spent.multiply(BigDecimal(daysInMonth)).divide(BigDecimal(day), 2, RoundingMode.HALF_UP)
    val remainingDays = maxOf(1, daysInMonth - day)
    val isOver = budget > BigDecimal.ZERO && spent > budget
    val pct = if (budget > BigDecimal.ZERO) spent.toDouble() / budget.toDouble() * 100 else 0.0
    val barColor = when { isOver -> LedgerColors.Negative; pct > 80 -> LedgerColors.Warning; else -> LedgerColors.TextSecondary }
    LedgerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryDot(category); Spacer(Modifier.width(8.dp))
            Text(category, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (budget > BigDecimal.ZERO) Num("${pct.toInt()}%", color = barColor)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Num(Fmt.money(spent), size = 18.sp)
            if (budget > BigDecimal.ZERO) Text(" of ${Fmt.money(budget)}", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        ProgressLine((pct / 100).toFloat().coerceIn(0f, 1f), color = barColor)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                isOver -> "${Fmt.money(spent - budget)} over budget"
                budget > BigDecimal.ZERO -> "${Fmt.money((budget - spent).max(BigDecimal.ZERO))} remaining"
                else -> "No limit set"
            }, style = MaterialTheme.typography.bodySmall, color = if (isOver) LedgerColors.Negative else LedgerColors.TextSecondary,
                modifier = Modifier.weight(1f))
            AmountField("Monthly limit", limitText, onLimit, Modifier.width(150.dp))
        }
        if (budget > BigDecimal.ZERO && spent > BigDecimal.ZERO) {
            val daily = (budget - spent).max(BigDecimal.ZERO).divide(BigDecimal(remainingDays), 2, RoundingMode.HALF_UP)
            Spacer(Modifier.height(8.dp))
            Text("At this pace, about ${Fmt.money(projected)} by month end. To stay near your target, average ${Fmt.money(daily)}/day for the remaining $remainingDays days.",
                style = MaterialTheme.typography.labelSmall, color = if (projected > budget) LedgerColors.Warning else LedgerColors.TextMuted)
        }
    }
}
