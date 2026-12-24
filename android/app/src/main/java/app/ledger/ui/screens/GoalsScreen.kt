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

private val GOAL_LABELS = listOf(
    "emergency_fund" to "Emergency fund", "debt_payoff" to "Debt payoff", "savings" to "Savings",
    "spending_reduction" to "Spending reduction", "custom" to "Custom goal",
)

private fun Goal.progress(): Double =
    if (target_amount > BigDecimal.ZERO) (current_amount.toDouble() / target_amount.toDouble() * 100).coerceIn(0.0, 100.0) else 0.0

private fun Goal.monthlyNeed(): BigDecimal? {
    val remaining = (target_amount - current_amount).max(BigDecimal.ZERO)
    val due = Fmt.date(deadline) ?: return null
    if (remaining.signum() == 0) return null
    val days = maxOf(1L, ChronoUnit.DAYS.between(LocalDate.now(), due))
    return remaining.divide(BigDecimal(maxOf(1.0, days / 30.44)), 2, RoundingMode.HALF_UP)
}

private fun Goal.input(status: String = this.status) = GoalInput(name, goal_type, target_amount, current_amount, deadline, status)

@Composable
fun GoalsScreen() {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val data = rememberResource(session.dataVersion) { api.get<List<Goal>>("/goals") }
    var form by remember { mutableStateOf<Goal?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Goal?>(null) }

    fun setStatus(goal: Goal, status: String) = scope.launch {
        if (messenger.attempt { val saved = api.put<Goal>("/goals/${goal.id}", goal.input(status)); data.update { l -> l.map { if (it.id == saved.id) saved else it } } })
            session.changed()
    }

    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") {
            PageHeader("Goals", "Turn a financial intention into a visible next step.") {
                IconButton(onClick = { form = null; creating = true }) { Icon(Icons.Outlined.Add, "New goal", tint = LedgerColors.Primary) }
            }
        }
        resourceItems(data) { goals ->
            if (goals.isEmpty()) item("empty") {
                EmptyState("No goals yet", "Start with one target: an emergency fund, debt payoff, or savings milestone.",
                    actionLabel = "Create your first goal", onAction = { form = null; creating = true })
            }
            items(goals.filter { it.status == "active" }, key = { it.id }) { goal ->
                LedgerCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Flag, null, tint = LedgerColors.Primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(goal.name, style = MaterialTheme.typography.titleSmall)
                            Text(GOAL_LABELS.firstOrNull { it.first == goal.goal_type }?.second ?: "Goal", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { deleting = goal }) { Icon(Icons.Outlined.Delete, "Delete ${goal.name}", tint = LedgerColors.TextMuted) }
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num(Fmt.money(goal.current_amount), size = 24.sp, modifier = Modifier.weight(1f))
                        Text("of ${Fmt.money(goal.target_amount)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    ProgressLine((goal.progress() / 100).toFloat(), color = LedgerColors.Primary, height = 9.dp)
                    Row(Modifier.padding(top = 8.dp)) {
                        Text("${goal.progress().toInt()}% complete", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Text(goal.deadline?.let { "Due " + Fmt.day(it, year = true) } ?: "No deadline", style = MaterialTheme.typography.labelSmall)
                    }
                    goal.monthlyNeed()?.let {
                        Text("Aim for about ${Fmt.money(it)}/month to reach this goal.", style = MaterialTheme.typography.bodySmall,
                            color = LedgerColors.TextSecondary, modifier = Modifier.padding(top = 10.dp))
                    }
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Update progress", { creating = false; form = goal }, Modifier.weight(1f))
                        SecondaryButton("Pause", { setStatus(goal, "paused") })
                        if (goal.current_amount >= goal.target_amount) SecondaryButton("Done", { setStatus(goal, "completed") }, color = LedgerColors.Positive)
                    }
                }
            }
            val paused = goals.filter { it.status == "paused" }
            if (paused.isNotEmpty()) item("paused-h") { SectionHeader("Paused") }
            items(paused, key = { it.id }) { goal ->
                LedgerCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Pause, null, tint = LedgerColors.Warning, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
                        Text("${goal.name} · ${Fmt.money(goal.current_amount)} / ${Fmt.money(goal.target_amount)}",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        LinkButton("Resume", { setStatus(goal, "active") })
                    }
                }
            }
            val done = goals.filter { it.status == "completed" }
            if (done.isNotEmpty()) item("done") {
                LedgerCard {
                    SectionHeader("Completed goals")
                    done.forEach { goal ->
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = LedgerColors.Positive, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(10.dp))
                            Text(goal.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text("${Fmt.money(goal.current_amount)} / ${Fmt.money(goal.target_amount)}", style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = { deleting = goal }) { Icon(Icons.Outlined.Delete, "Delete ${goal.name}", tint = LedgerColors.TextMuted) }
                        }
                    }
                }
            }
        }
    }

    if (creating || form != null) {
        val editing = form
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var type by remember(editing) { mutableStateOf(editing?.goal_type ?: "savings") }
        var target by remember(editing) { mutableStateOf(editing?.target_amount?.stripTrailingZeros()?.toPlainString() ?: "") }
        var current by remember(editing) { mutableStateOf(editing?.current_amount?.stripTrailingZeros()?.toPlainString() ?: "0") }
        var deadline by remember(editing) { mutableStateOf(editing?.deadline) }
        var saving by remember { mutableStateOf(false) }
        LedgerSheet(if (editing != null) "Update goal" else "New goal", onDismiss = { form = null; creating = false }) {
            Field("Goal name", name, { name = it.take(120) }, placeholder = "e.g. Emergency fund")
            SelectField("Type", GOAL_LABELS, type, { type = it })
            AmountField("Target amount", target, { target = it })
            AmountField("Current amount", current, { current = it })
            DateField("Deadline (optional)", deadline, { deadline = it }, clearable = true)
            PrimaryButton(if (editing != null) "Save changes" else "Create goal", busy = saving, modifier = Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && (parseAmount(target) ?: BigDecimal.ZERO) > BigDecimal.ZERO && parseAmount(current) != null,
                onClick = {
                    scope.launch {
                        saving = true
                        val input = GoalInput(name.trim(), type, parseAmount(target)!!, parseAmount(current)!!, deadline, editing?.status ?: "active")
                        if (messenger.attempt {
                                if (editing != null) api.put<Goal>("/goals/${editing.id}", input) else api.post<Goal>("/goals", input)
                            }) {
                            messenger.show(if (editing != null) "Goal updated" else "Goal created")
                            form = null; creating = false; session.changed()
                        }
                        saving = false
                    }
                })
        }
    }
    deleting?.let { goal ->
        ConfirmDialog("Delete “${goal.name}”?", "The goal and its progress will be removed.", "Delete", destructive = true,
            onDismiss = { deleting = null },
            onConfirm = { scope.launch { if (messenger.attempt { api.delete("/goals/${goal.id}") }) { data.update { l -> l.filter { it.id != goal.id } }; session.changed() } } })
    }
}
