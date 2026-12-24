package app.ledger.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.core.Fmt
import app.ledger.core.Goal
import app.ledger.core.ImportJob
import app.ledger.core.InsightFeedback
import app.ledger.core.RecurringRule
import app.ledger.core.a
import app.ledger.core.asNumber
import app.ledger.core.b
import app.ledger.core.d
import app.ledger.core.i
import app.ledger.core.n
import app.ledger.core.o
import app.ledger.core.objects
import app.ledger.core.obj
import app.ledger.core.orZero
import app.ledger.core.s
import app.ledger.core.strings
import app.ledger.ui.LocalPrefs
import app.ledger.ui.LocalSession
import app.ledger.ui.Screen
import app.ledger.ui.components.BarGroup
import app.ledger.ui.components.CashFlowBars
import app.ledger.ui.components.CategoryDot
import app.ledger.ui.components.Divider
import app.ledger.ui.components.Donut
import app.ledger.ui.components.Label
import app.ledger.ui.components.LedgerCard
import app.ledger.ui.components.LinkButton
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.Notice
import app.ledger.ui.components.Num
import app.ledger.ui.components.PageHeader
import app.ledger.ui.components.Pill
import app.ledger.ui.components.PrimaryButton
import app.ledger.ui.components.ProgressLine
import app.ledger.ui.components.ScreenList
import app.ledger.ui.components.SecondaryButton
import app.ledger.ui.components.Slice
import app.ledger.ui.components.StatTile
import app.ledger.ui.components.Tone
import app.ledger.ui.components.humanize
import app.ledger.ui.components.rememberResource
import app.ledger.ui.components.resourceItems
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.math.BigDecimal

val TIME_RANGES = listOf(
    "this_month" to "This month", "30d" to "30 days", "3m" to "3 months", "current_year" to "This year", "all" to "All time",
)

private class DashboardData(
    val summary: JsonObject,
    val history: JsonObject?,
    val anomalies: List<JsonObject>,
    val forecast: JsonObject?,
    val goals: List<Goal>,
    val jobs: List<ImportJob>,
    val rules: List<RecurringRule>,
    val budgetCount: Int,
    val position: JsonObject?,
    val positionError: String?,
    val comparison: JsonObject?,
    val proactive: List<JsonObject>,
)

private data class NextAction(val title: String, val reason: String, val label: String, val run: () -> Unit)

@Composable
fun DashboardScreen(onNavigate: (Screen, String?) -> Unit, onAdd: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var range by rememberSaveable { mutableStateOf("this_month") }
    val data = rememberResource(range, session.dataVersion) {
        coroutineScope {
            val today = Fmt.today()
            val summary = async { api.json("/summary?range=$range").obj()!! }
            val history = async { runCatching { api.json("/summary?range=all").obj() }.getOrNull() }
            val anomalies = async { runCatching { api.json("/analytics/anomalies?range=$range").obj().a("items").objects() }.getOrDefault(emptyList()) }
            val forecast = async { runCatching { api.json("/analytics/forecast").obj() }.getOrNull() }
            val goals = async { runCatching { api.get<List<Goal>>("/goals") }.getOrDefault(emptyList()) }
            val jobs = async { runCatching { api.get<List<ImportJob>>("/imports/jobs?limit=10") }.getOrDefault(emptyList()) }
            val rules = async { runCatching { api.get<List<RecurringRule>>("/recurring") }.getOrDefault(emptyList()) }
            val budgets = async { runCatching { api.json("/budgets") }.getOrNull() }
            val position = async { runCatching { api.json("/daily-position?as_of=$today").obj() } }
            val comparison = async { runCatching { api.json("/analytics/compare?days=30&end=$today").obj() }.getOrNull() }
            val proactive = async { runCatching { (api.json("/insights/proactive") as? kotlinx.serialization.json.JsonArray)?.objects().orEmpty() }.getOrDefault(emptyList()) }
            val positionResult = position.await()
            DashboardData(
                summary.await(), history.await(), anomalies.await(), forecast.await(), goals.await(), jobs.await(),
                rules.await(), (budgets.await() as? kotlinx.serialization.json.JsonArray)?.size ?: 0,
                positionResult.getOrNull(), positionResult.exceptionOrNull()?.message, comparison.await(), proactive.await(),
            )
        }
    }

    ScreenList(refreshing = data.refreshing, onRefresh = { data.reload() }) {
        item("header") {
            val name = session.profile?.display_name?.substringBefore(' ')
            PageHeader("Dashboard", subtitle = if (name != null) "Hi $name, here's where your money stands." else null)
        }
        item("ranges") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TIME_RANGES.forEach { (id, label) ->
                    FilterChip(
                        selected = range == id, onClick = { range = id }, label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary,
                            containerColor = LedgerColors.Surface, labelColor = LedgerColors.TextSecondary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(true, range == id,
                            borderColor = LedgerColors.Border, selectedBorderColor = LedgerColors.Primary.copy(alpha = 0.4f)),
                    )
                }
            }
        }
        if (session.profile?.onboarding_completed == false) {
            item("setup") { SetupCard(onAddActivity = onAdd) }
        }
        resourceItems(data) { d ->
            val summary = d.summary
            val quality = summary.o("data_quality")
            val allQuality = d.history.o("data_quality") ?: quality

            if (quality.i("currency_mismatch_count").orZero() > 0) {
                item("mismatch") {
                    Notice("Your accounts use a different currency from your Ledger currency, so combined totals would be wrong. Review your accounts or currency setting first.",
                        Tone.Warning) { LinkButton("Review accounts", { onNavigate(Screen.Accounts, null) }) }
                }
                return@resourceItems
            }

            val goal = d.goals.firstOrNull { it.status == "active" }
            if (goal != null) item("goal") { GoalStrip(goal) { onNavigate(Screen.Goals, null) } }

            val warnings = quality.a("warnings").strings()
            if (warnings.isNotEmpty()) item("quality") { QualityNotice(quality.s("coverage") ?: "limited", warnings) }

            item("figures") { Figures(summary) }

            val nextAction = nextAction(allQuality, d, session.profile?.onboarding_completed == false, onAdd, onNavigate)
            item("position") {
                DailyPosition(d.position, d.positionError, nextAction, onNavigate,
                    onReviewed = { data.reload() })
            }

            item("compare") { ComparisonCallout(d.comparison, allQuality, onAdd) { onNavigate(Screen.Analytics, null) } }

            val activeJobs = d.jobs.filter { it.status in setOf("failed", "cancelled", "pending", "processing") }.take(5)
            if (activeJobs.isNotEmpty()) {
                item("imports") {
                    ImportJobsCard(activeJobs, onChanged = { data.reload() }, onUploadAgain = onAdd)
                }
            }

            val recurring = summary.a("recurring").objects()
            if (recurring.isNotEmpty()) item("recurring") { RecurringCard(recurring, d.rules) { data.reload() } }

            item("anomalies") { AnomaliesCard(d.anomalies) { onNavigate(Screen.Transactions, it) } }

            item("cashflow") { CashFlowCard(summary) }
            item("categories") { CategoryCard(summary) { onNavigate(Screen.Transactions, it) } }

            d.forecast?.let { forecast -> item("forecast") { ForecastCard(forecast, summary) } }

            val merchants = summary.a("top_merchants").objects()
            if (merchants.isNotEmpty()) item("merchants") { TopMerchants(merchants) }

            val claims = summary.a("insight_claims").objects()
            val insights = summary.a("insights").strings()
            if (claims.isNotEmpty() || insights.isNotEmpty()) {
                item("look-at") {
                    WhatToLookAt(claims, insights) { claim ->
                        when (claim.s("action_type")) {
                            "open_goals" -> onNavigate(Screen.Goals, null)
                            "view_analytics" -> onNavigate(Screen.Analytics, null)
                            else -> onNavigate(Screen.Transactions, null)
                        }
                    }
                }
            }
            if (d.proactive.isNotEmpty()) item("proactive") { ProactiveCard(d.proactive) { onNavigate(Screen.Transactions, null) } }
        }
    }
}

private fun nextAction(
    q: JsonObject?, d: DashboardData, needsSetup: Boolean, onAdd: () -> Unit, onNavigate: (Screen, String?) -> Unit,
): NextAction? {
    if (needsSetup) return null
    val count = { key: String -> q.i(key) ?: 0 }
    return when {
        count("transaction_count") == 0 -> NextAction("Add your first transactions",
            "Start with a few entries or import a statement to get a useful spending picture.", "Add or import", onAdd)
        count("failed_imports") > 0 -> NextAction("Review a failed statement import",
            "${count("failed_imports")} statement import${if (count("failed_imports") == 1) " needs" else "s need"} attention before all rows are in your ledger.",
            "Review imports") { onNavigate(Screen.Imports, null) }
        count("pending_transactions") > 0 -> NextAction("Review pending transactions",
            "${count("pending_transactions")} entries are excluded from committed totals until you review them.",
            "Review pending") { onNavigate(Screen.Transactions, "pending") }
        count("uncategorized_count") > 0 -> NextAction("Improve your categories",
            "${count("uncategorized_count")} entries are uncategorized or marked Other, which makes category comparisons less useful.",
            "Review uncategorized") { onNavigate(Screen.Transactions, "Other") }
        count("unassigned_account_count") > 0 -> NextAction("Assign transactions to accounts",
            "${count("unassigned_account_count")} non-cash entries are not linked to an account, so account balances may be incomplete.",
            "Review accounts") { onNavigate(Screen.Accounts, null) }
        count("stale_account_count") > 0 -> NextAction("Reconcile an account balance",
            "${count("stale_account_count")} active account${if (count("stale_account_count") == 1) " has" else "s have"} no recent reconciliation.",
            "Reconcile") { onNavigate(Screen.Accounts, null) }
        d.budgetCount == 0 -> NextAction("Set one spending target",
            "A budget gives you a personal reference point for the next month. You can start with a suggested amount based on your history.",
            "Set a budget") { onNavigate(Screen.Budgets, null) }
        d.goals.isEmpty() -> NextAction("Choose a financial goal",
            "A goal turns your monthly picture into a concrete plan you can track.", "Create a goal") { onNavigate(Screen.Goals, null) }
        else -> null
    }
}

private fun Int?.orZero() = this ?: 0

@Composable
private fun GoalStrip(goal: Goal, onClick: () -> Unit) {
    val progress = if (goal.target_amount > BigDecimal.ZERO) (goal.current_amount.toDouble() / goal.target_amount.toDouble()).toFloat() else 0f
    LedgerCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Next goal")
                Text(goal.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Num("${(progress * 100).toInt().coerceIn(0, 100)}%", color = LedgerColors.Primary)
        }
        Spacer(Modifier.height(10.dp))
        ProgressLine(progress, color = LedgerColors.Primary)
        Spacer(Modifier.height(6.dp))
        Text("${Fmt.money(goal.current_amount)} of ${Fmt.money(goal.target_amount)}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun QualityNotice(coverage: String, warnings: List<String>) {
    var open by remember { mutableStateOf(false) }
    Notice("Analysis confidence: $coverage", Tone.Warning) {
        if (open) Text(warnings.joinToString(" · ") + ". Insights use only the data currently in Ledger.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        LinkButton(if (open) "Hide" else "Details", { open = !open }, color = LedgerColors.Warning)
    }
}

@Composable
private fun Figures(summary: JsonObject) {
    val income = summary.n("income").orZero()
    val expenses = summary.n("expenses").orZero()
    val saved = income - expenses
    val categories = summary.o("by_category")?.count { (it.value.asNumber() ?: BigDecimal.ZERO) > BigDecimal.ZERO } ?: 0
    val rate = if (income > BigDecimal.ZERO) (saved.toDouble() / income.toDouble() * 100).toInt() else null
    val cashNet = summary.n("cash_net").orZero()
    val hasCash = summary.n("cash_income").orZero() > BigDecimal.ZERO || summary.n("cash_expenses").orZero() > BigDecimal.ZERO
    val closing = summary.n("closing_balance")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (closing != null) {
            LedgerCard {
                Label("Closing balance")
                Spacer(Modifier.height(4.dp))
                Num(Fmt.money(closing), size = 30.sp, weight = FontWeight.Medium)
                val period = Fmt.range(summary.s("period_start"), summary.s("period_end"))
                if (period.isNotEmpty()) Text(period, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Income", Fmt.money(income), Modifier.weight(1f), sub = if (income > BigDecimal.ZERO) "Recorded credits" else "No credits recorded")
            StatTile("Spending", Fmt.money(expenses), Modifier.weight(1f),
                sub = if (categories > 0) "Across $categories categor${if (categories == 1) "y" else "ies"}" else "No spending recorded")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Saved", Fmt.money(saved), Modifier.weight(1f), sub = rate?.let { "$it% of income" } ?: "No income recorded",
                tone = if (saved > BigDecimal.ZERO) LedgerColors.Positive else LedgerColors.Text)
            StatTile("Recurring", summary.a("recurring").size.toString(), Modifier.weight(1f), sub = "Payments detected")
        }
        if (hasCash) StatTile("Cash net", Fmt.money(cashNet), sub = "Physical cash, not in a bank")
    }
}

@Composable
private fun DailyPosition(position: JsonObject?, error: String?, next: NextAction?, onNavigate: (Screen, String?) -> Unit, onReviewed: () -> Unit) {
    val api = LocalSession.current.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    if (error != null) {
        Notice("Today's position could not load. $error. Refresh before relying on these numbers.", Tone.Error)
        return
    }
    if (position == null) return
    val reasons = position.a("reasons").strings()
    val currency = position.s("currency")
    val ready = position.s("status") == "ready"
    var why by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    val missingReview = reasons.any { it.startsWith("Confirm that this month's bills") || it.startsWith("Review obligations again") }
    val urgent = reasons.filterNot { it.startsWith("Variable future income") }
    val suggested = next ?: urgent.firstOrNull()?.let {
        NextAction("Make this estimate reliable", it, "Review accounts and budgets") { onNavigate(Screen.Accounts, null) }
    }

    LedgerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Today", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Num("${Fmt.day(position.s("as_of"), year = true)} · ${currency.orEmpty()}", size = 12.sp, color = LedgerColors.TextMuted)
        }
        Spacer(Modifier.height(4.dp))
        Pill(if (ready) "Estimate available" else "Estimate withheld until data is reviewed",
            color = if (ready) LedgerColors.Positive else LedgerColors.Warning,
            background = if (ready) LedgerColors.PositiveSoft else LedgerColors.WarningSoft)
        Spacer(Modifier.height(14.dp))
        Fact("Safe to spend, estimate", position.n("safe_to_spend_estimate"), currency, "Future income excluded", lead = true)
        val rows = listOf(
            Triple("Cash across accounts", position.n("cash_available"), "Fresh, reconciled cash accounts only"),
            Triple("Reserved to month end", position.n("reserve_remaining"), "Remaining budgets and confirmed bills"),
            Triple("Income this month", position.n("income"), null),
            Triple("Committed spending", position.n("committed_spend"), "Categories with confirmed recurring rules"),
            Triple("Flexible spending", position.n("flexible_spend"), "All other categories"),
        )
        rows.chunked(2).forEach { pair ->
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { (label, value, hint) -> Column(Modifier.weight(1f)) { Fact(label, value, currency, hint) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        val upcoming = position.a("upcoming_obligations").objects()
        if (upcoming.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Upcoming bills", style = MaterialTheme.typography.labelLarge)
            upcoming.take(3).forEach { bill ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("${bill.s("description")} · ${Fmt.day(bill.s("due_date"))}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Num(Fmt.money(bill.n("amount"), currency), size = 12.sp)
                }
            }
            if (upcoming.size > 3) Text("${upcoming.size - 3} more", style = MaterialTheme.typography.bodySmall)
        }
        LinkButton(if (why) "Hide details" else "What affects this estimate", { why = !why })
        if (why) {
            if (reasons.isNotEmpty()) Text(reasons.joinToString(" "), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text(position.s("method").orEmpty(), style = MaterialTheme.typography.labelSmall)
        }
        if (suggested != null) {
            Spacer(Modifier.height(12.dp))
            Divider()
            Spacer(Modifier.height(12.dp))
            Text("Next action: ${suggested.title}", style = MaterialTheme.typography.titleSmall)
            Text(suggested.reason, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
            PrimaryButton(suggested.label, suggested.run, modifier = Modifier.fillMaxWidth())
        }
        if (missingReview) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton(if (reviewing) "Close obligations review" else "Review this month's obligations",
                { reviewing = !reviewing }, modifier = Modifier.fillMaxWidth())
            if (reviewing) {
                Spacer(Modifier.height(10.dp))
                Text("Review your budgets and confirmed recurring payments first. This confirmation expires after seven days or when those plans change.",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(confirmed, { confirmed = it }, colors = CheckboxDefaults.colors(checkedColor = LedgerColors.Primary, checkmarkColor = LedgerColors.PrimaryInk))
                    Text("I have included all expected bills and planned spending for the rest of this month.", style = MaterialTheme.typography.bodyMedium)
                }
                PrimaryButton("Record review", enabled = confirmed, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        if (messenger.attempt { api.postJson("/daily-position/review", buildJsonObject { put("confirmed", true) }) }) {
                            messenger.show("Obligations review recorded")
                            reviewing = false
                            onReviewed()
                        }
                    }
                })
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: BigDecimal?, currency: String?, hint: String?, lead: Boolean = false) {
    Column {
        Label(label)
        Spacer(Modifier.height(2.dp))
        if (value == null) Text("Not verified", style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextMuted)
        else Num(Fmt.money(value, currency), size = if (lead) 24.sp else 15.sp, weight = FontWeight.Medium,
            color = if (lead) LedgerColors.Primary else LedgerColors.Text)
        if (hint != null) Text(hint, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ComparisonCallout(comparison: JsonObject?, quality: JsonObject?, onAdd: () -> Unit, onOpen: () -> Unit) {
    if (comparison == null) {
        Notice("The period comparison could not load. Open Analytics or refresh to try again.")
        return
    }
    val current = comparison.o("current")
    val previous = comparison.o("previous")
    val enough = comparison.s("status") == "ready" && (current.i("transaction_count") ?: 0) >= 5 && (previous.i("transaction_count") ?: 0) >= 5
    if (enough) {
        val change = comparison.o("changes").n("expenses").orZero()
        val percent = comparison.o("changes").d("expenses_percent")
        val verb = when { change > BigDecimal.ZERO -> "rose"; change < BigDecimal.ZERO -> "fell"; else -> "was unchanged" }
        LedgerCard {
            Text("Last 30 days vs the 30 before", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text("Spending $verb by ${Fmt.money(change.abs())}" + (percent?.let { " (${Fmt.percent(kotlin.math.abs(it), 1)})" } ?: "") +
                ". Based on ${current.i("transaction_count")} current and ${previous.i("transaction_count")} prior posted transactions.",
                style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Open comparison", onOpen)
        }
    } else if ((quality.i("transaction_count") ?: 0) > 0) {
        LedgerCard {
            Text("Not enough history to compare yet", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text("Ledger needs at least five posted transactions in each of two consecutive 30-day windows. Add or import older activity to build a comparison.",
                style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Add or import activity", onAdd)
        }
    }
}

@Composable
fun ImportJobsCard(jobs: List<ImportJob>, onChanged: () -> Unit, onUploadAgain: () -> Unit) {
    val api = LocalSession.current.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    fun act(job: ImportJob, success: String, block: suspend () -> Unit) {
        scope.launch {
            busy = job.id
            if (messenger.attempt(block)) { messenger.show(success); onChanged() }
            busy = null
        }
    }
    LedgerCard {
        Text("Statement imports", style = MaterialTheme.typography.titleSmall)
        jobs.forEach { job ->
            Spacer(Modifier.height(10.dp))
            Divider()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(job.file_name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val progress = if (job.status == "processing" && (job.total_rows ?: 0) > 0) " · ${job.processed_rows}/${job.total_rows} rows" else ""
                    Text(humanize(job.status) + progress, style = MaterialTheme.typography.bodySmall,
                        color = if (job.status == "failed") LedgerColors.Negative else LedgerColors.TextSecondary)
                    job.error_message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (job.status in setOf("failed", "cancelled")) {
                    IconButton(onClick = {
                        act(job, "Import dismissed") { api.delete("/imports/jobs/${job.id}") }
                    }, enabled = busy != job.id) { Icon(Icons.Outlined.Close, contentDescription = "Dismiss import ${job.file_name}") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    job.status in setOf("failed", "cancelled") && job.can_retry -> SecondaryButton(
                        if (busy == job.id) "Retrying" else "Retry", { act(job, "Import retry started") { api.postJson("/imports/jobs/${job.id}/retry") } },
                        enabled = busy != job.id)
                    job.status in setOf("failed", "cancelled") -> SecondaryButton("Upload again", onUploadAgain)
                    job.status in setOf("done", "completed") -> {}
                    else -> SecondaryButton(if (busy == job.id) "Cancelling" else "Cancel",
                        { act(job, "Import cancelled") { api.postJson("/imports/jobs/${job.id}/cancel") } }, enabled = busy != job.id)
                }
            }
        }
    }
}

@Composable
private fun RecurringCard(payments: List<JsonObject>, rules: List<RecurringRule>, onChanged: () -> Unit) {
    val api = LocalSession.current.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    LedgerCard {
        Text("Likely recurring payments", style = MaterialTheme.typography.titleSmall)
        Text("Confirm the ones that are real bills so Ledger can reserve money for them.", style = MaterialTheme.typography.bodySmall)
        payments.take(4).forEach { payment ->
            val description = payment.s("description").orEmpty()
            val confirmed = rules.any { it.description == description && it.category == payment.s("category") }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(description, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${humanize(payment.s("cadence").orEmpty())} · next ${Fmt.day(payment.s("next_expected"))}",
                        style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Num(Fmt.money(payment.n("average_amount")))
                    if (confirmed) Pill("Confirmed", LedgerColors.Positive, LedgerColors.PositiveSoft)
                    else LinkButton(if (busy == description) "Confirming" else "Confirm", {
                        scope.launch {
                            busy = description
                            val ok = messenger.attempt {
                                api.postJson("/recurring", buildJsonObject {
                                    listOf("description", "category", "cadence").forEach { key -> payment.s(key)?.let { put(key, it) } }
                                    listOf("average_amount", "minimum_amount", "maximum_amount").forEach { key -> put(key, payment.n(key).orZero().toPlainString()) }
                                    payment.s("next_expected")?.let { put("next_expected", it) }
                                    put("confidence", payment.d("confidence") ?: 0.5)
                                    put("status", "active")
                                    put("confirmed", true)
                                    putJsonArray("evidence_transaction_ids") {
                                        payment.a("evidence").objects().mapNotNull { it.s("transaction_id") }.forEach { add(JsonPrimitive(it)) }
                                    }
                                })
                            }
                            busy = null
                            if (ok) { messenger.show("Recurring payment confirmed"); onChanged() }
                        }
                    })
                }
            }
        }
    }
}

@Composable
internal fun AnomaliesCard(anomalies: List<JsonObject>, onOpen: (String?) -> Unit) {
    val dismissed = remember { mutableStateListOf<String>().apply { addAll(LocalPrefs.dismissedAnomalies()) } }
    var showAll by remember { mutableStateOf(false) }
    val visible = anomalies.filter { it.s("transaction_id") !in dismissed }
    if (visible.isEmpty()) return
    LedgerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Unusual activity", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(6.dp))
            Num(visible.size.toString(), color = LedgerColors.TextMuted)
        }
        visible.take(if (showAll) 20 else 3).forEach { anomaly ->
            val id = anomaly.s("transaction_id").orEmpty()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val severity = anomaly.s("severity") ?: "medium"
                        Pill(humanize(severity), color = if (severity == "high") LedgerColors.Negative else LedgerColors.Warning,
                            background = if (severity == "high") LedgerColors.NegativeSoft else LedgerColors.WarningSoft)
                        Spacer(Modifier.width(8.dp))
                        Text(Fmt.day(anomaly.s("date")), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(anomaly.s("message").orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    LinkButton("Review transaction", { onOpen(anomaly.s("category")) })
                }
                IconButton(onClick = { LocalPrefs.dismissAnomaly(id); dismissed.add(id) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Dismiss this alert", tint = LedgerColors.TextMuted)
                }
            }
        }
        if (visible.size > 3) LinkButton(if (showAll) "Show fewer" else "Show ${visible.size - 3} more", { showAll = !showAll })
    }
}

@Composable
internal fun CashFlowCard(summary: JsonObject) {
    var byDay by remember { mutableStateOf(false) }
    val months = summary.o("by_month")?.entries?.sortedBy { it.key }.orEmpty()
    val days = summary.o("by_day")?.entries?.sortedBy { it.key }?.takeLast(14).orEmpty()
    val useDays = byDay || months.size < 2
    val groups = if (useDays) days.map { (key, value) ->
        BarGroup(Fmt.day(key).substringBefore(' '), value.obj().d("income")?.toFloat() ?: 0f, value.obj().d("expenses")?.toFloat() ?: 0f)
    } else months.takeLast(6).map { (key, value) ->
        BarGroup(Fmt.month(key, year = false), value.obj().d("income")?.toFloat() ?: 0f, value.obj().d("expenses")?.toFloat() ?: 0f)
    }
    LedgerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cash flow", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (months.size >= 2) LinkButton(if (useDays) "By month" else "By day", { byDay = !useDays })
        }
        Spacer(Modifier.height(12.dp))
        if (groups.isEmpty() || groups.all { it.income == 0f && it.expense == 0f }) {
            Text("No money in or out in this period.", style = MaterialTheme.typography.bodySmall)
        } else CashFlowBars(groups)
    }
}

@Composable
internal fun CategoryCard(summary: JsonObject, onOpen: (String) -> Unit) {
    val rows = summary.o("by_category")?.entries
        ?.map { it.key to (it.value.asNumber() ?: BigDecimal.ZERO) }
        ?.filter { it.second > BigDecimal.ZERO }
        ?.sortedByDescending { it.second }.orEmpty()
    LedgerCard {
        Text("Spending by category", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        if (rows.isEmpty()) {
            Text("No spending in this period.", style = MaterialTheme.typography.bodySmall)
            return@LedgerCard
        }
        val total = rows.fold(BigDecimal.ZERO) { acc, row -> acc + row.second }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Donut(rows.take(7).map { Slice(it.first, it.second.toFloat(), LedgerColors.category(it.first)) } +
                listOfNotNull(rows.drop(7).takeIf { it.isNotEmpty() }?.let { rest ->
                    Slice("Everything else", rest.fold(BigDecimal.ZERO) { a, r -> a + r.second }.toFloat(), LedgerColors.Surface2)
                }), "Spent", Fmt.compact(total))
        }
        Spacer(Modifier.height(12.dp))
        rows.take(7).forEach { (name, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryDot(name)
                Spacer(Modifier.width(8.dp))
                Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Num("${(value.toDouble() / total.toDouble() * 100).toInt()}%", size = 12.sp, color = LedgerColors.TextMuted)
                Spacer(Modifier.width(10.dp))
                Num(Fmt.money(value))
            }
            LinkButton("See $name", { onOpen(name) }, color = LedgerColors.TextSecondary)
        }
    }
}

@Composable
internal fun ForecastCard(forecast: JsonObject, summary: JsonObject) {
    val actual = summary.o("by_category")
    val rows = forecast.o("by_category")?.entries?.map { (category, value) ->
        Triple(category, value.obj().d("projected_30d") ?: 0.0, value.obj().s("trend"))
    }?.filter { it.second > 0 }?.sortedByDescending { it.second }?.take(6).orEmpty()
    if (rows.isEmpty()) return
    val max = rows.maxOf { maxOf(it.second, actual?.get(it.first)?.asNumber()?.toDouble() ?: 0.0) }.coerceAtLeast(1.0)
    LedgerCard {
        Text("Next 30 days, by category", style = MaterialTheme.typography.titleSmall)
        Text("Projected from your recent months. Bars show projected spend; the faint bar is this period so far.",
            style = MaterialTheme.typography.bodySmall)
        rows.forEach { (category, projected, trend) ->
            val spent = actual?.get(category)?.asNumber()?.toDouble() ?: 0.0
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(category, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                trend?.let { Pill(humanize(it)) }
                Spacer(Modifier.width(8.dp))
                Num(Fmt.money(projected))
            }
            Spacer(Modifier.height(4.dp))
            ProgressLine((projected / max).toFloat(), color = LedgerColors.category(category))
            Spacer(Modifier.height(2.dp))
            ProgressLine((spent / max).toFloat(), color = LedgerColors.TextMuted.copy(alpha = 0.5f), height = 3.dp)
        }
        forecast.a("budget_warnings").forEach { warning ->
            Spacer(Modifier.height(8.dp))
            val text = (warning as? JsonPrimitive)?.content ?: warning.obj().s("message") ?: warning.toString()
            Notice(text, Tone.Warning)
        }
    }
}

@Composable
private fun TopMerchants(merchants: List<JsonObject>) {
    LedgerCard {
        Text("Top merchants", style = MaterialTheme.typography.titleSmall)
        merchants.take(6).forEachIndexed { index, merchant ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Num("${index + 1}", color = LedgerColors.TextMuted, modifier = Modifier.width(20.dp))
                Text(merchant.s("merchant").orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Num(Fmt.money(merchant.n("amount")))
            }
        }
    }
}

@Composable
internal fun FeedbackButtons(id: String, options: List<Pair<String, String>>) {
    val api = LocalSession.current.api
    val scope = rememberCoroutineScope()
    var given by remember(id) { mutableStateOf(LocalPrefs.feedbackGiven(id)) }
    if (given != null) {
        Text("Marked ${given!!.replace('_', ' ')}", style = MaterialTheme.typography.labelSmall)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
        Text("Useful?", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
        options.forEach { (value, label) ->
            LinkButton(label, {
                given = value
                LocalPrefs.recordFeedback(id, value)
                // Feedback is optional and must not interrupt anything if it fails.
                scope.launch { runCatching { api.postJson("/insights/feedback", InsightFeedback(id, value)) } }
            }, color = LedgerColors.TextSecondary)
        }
    }
}

@Composable
private fun WhatToLookAt(claims: List<JsonObject>, insights: List<String>, onAction: (JsonObject) -> Unit) {
    LedgerCard {
        Text("What to look at", style = MaterialTheme.typography.titleSmall)
        if (claims.isNotEmpty()) claims.forEach { claim ->
            Spacer(Modifier.height(10.dp))
            Divider()
            Spacer(Modifier.height(10.dp))
            Text(claim.s("claim").orEmpty(), style = MaterialTheme.typography.bodyMedium)
            claim.s("recommended_action")?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            val evidence = claim.o("evidence").a("transaction_ids").size
            if (evidence > 0) Text("Based on $evidence transaction${if (evidence == 1) "" else "s"} · ${humanize(claim.s("confidence") ?: "medium")} confidence",
                style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(6.dp))
            SecondaryButton("Open", { onAction(claim) })
            claim.s("id")?.let { FeedbackButtons(it, listOf("helpful" to "Yes", "inaccurate" to "Not accurate", "too_generic" to "Too generic")) }
        } else insights.forEach {
            Spacer(Modifier.height(8.dp))
            Text("• $it", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ProactiveCard(insights: List<JsonObject>, onOpen: () -> Unit) {
    var snoozedKeys by remember { mutableStateOf(setOf<String>()) }
    val visible = insights.filter { val key = it.s("id") ?: it.s("text").orEmpty(); key !in snoozedKeys && !LocalPrefs.snoozed(key) }
    val api = LocalSession.current.api
    val scope = rememberCoroutineScope()
    LedgerCard {
        Text("Insights", style = MaterialTheme.typography.titleSmall)
        Text("Generated from your transactions, ordered by priority", style = MaterialTheme.typography.bodySmall)
        visible.forEach { insight ->
            val key = insight.s("id") ?: insight.s("text").orEmpty()
            var why by remember(key) { mutableStateOf(false) }
            val type = insight.s("type") ?: "info"
            val tone = when (type) { "warning" -> LedgerColors.Warning; "positive" -> LedgerColors.Positive; "tip" -> LedgerColors.Primary; else -> LedgerColors.Info }
            Spacer(Modifier.height(10.dp))
            Divider()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Pill(humanize(type) + if ((insight.i("priority") ?: 0) >= 4) " · High priority" else "", color = tone, background = tone.copy(alpha = 0.1f))
                    Spacer(Modifier.height(6.dp))
                    Text(insight.s("text").orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    insight.s("action")?.let { Text("Next step: $it", style = MaterialTheme.typography.bodySmall) }
                }
                IconButton(onClick = {
                    LocalPrefs.snooze(key)
                    snoozedKeys = snoozedKeys + key
                    insight.s("id")?.let { id -> scope.launch { runCatching { api.postJson("/insights/feedback", InsightFeedback(id, "snoozed")) } } }
                }) { Icon(Icons.Outlined.Close, contentDescription = "Snooze insight for 7 days", tint = LedgerColors.TextMuted) }
            }
            Row {
                if (insight.a("evidence").isNotEmpty()) LinkButton("View transactions", onOpen, color = LedgerColors.TextSecondary)
                if (insight.a("evidence").isNotEmpty() || insight.o("data_quality").s("coverage") != null) {
                    LinkButton(if (why) "Hide why" else "Why this?", { why = !why }, color = LedgerColors.TextSecondary)
                }
            }
            if (why) {
                val evidence = insight.a("evidence").size
                val period = insight.o("analysis").o("period")
                Text(buildString {
                    if (evidence > 0) append("Based on $evidence transaction${if (evidence == 1) "" else "s"}")
                    val range = Fmt.range(period.s("start"), period.s("end"))
                    if (range.isNotEmpty()) append(" from $range")
                    insight.o("data_quality").s("coverage")?.let { append(". Data coverage: $it") }
                    append(". ${humanize(insight.s("confidence") ?: "medium")} confidence.")
                }, style = MaterialTheme.typography.bodySmall)
            }
            insight.s("id")?.let { FeedbackButtons(it, listOf("helpful" to "Yes", "inaccurate" to "Needs correction", "too_generic" to "Too generic")) }
        }
        val hidden = insights.size - visible.size
        if (hidden > 0) Text("$hidden snoozed for 7 days", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
    }
}
