package app.ledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.ledger.core.AccountInput
import app.ledger.core.Fmt
import app.ledger.core.GoalInput
import app.ledger.core.Profile
import app.ledger.core.parseAmount
import app.ledger.ui.LocalSession
import app.ledger.ui.components.AmountField
import app.ledger.ui.components.DateField
import app.ledger.ui.components.Field
import app.ledger.ui.components.LedgerCard
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.PrimaryButton
import app.ledger.ui.components.SecondaryButton
import app.ledger.ui.components.SelectField
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal

val REGIONS = listOf(
    "IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia",
    "SG" to "Singapore", "AE" to "United Arab Emirates", "JP" to "Japan", "CH" to "Switzerland", "CN" to "China",
    "HK" to "Hong Kong", "OTHER" to "Other / prefer not to say",
)
val CURRENCIES = listOf("INR", "USD", "EUR", "GBP", "AED", "SGD", "CAD", "AUD", "JPY", "CHF", "CNY", "HKD")
val INCOME_PATTERNS = listOf(
    "regular" to "Regular salary", "irregular" to "Irregular or freelance", "mixed" to "A mix of both", "not_sure" to "Not sure",
)
val ACCOUNT_TYPES = listOf("savings" to "Savings", "current" to "Current / checking", "credit" to "Credit card", "wallet" to "Wallet", "cash" to "Cash")
val GOAL_TYPES = listOf(
    "emergency_fund" to "Emergency fund", "savings" to "Savings", "debt_payoff" to "Pay off debt",
    "spending_reduction" to "Spend less", "custom" to "Something else",
)

private val STEPS = listOf("Your setup", "An account", "A goal", "Start using Ledger")

/** The web app's first-run setup, shown at the top of Home until finished or skipped. */
@Composable
fun SetupCard(onAddActivity: () -> Unit) {
    val session = LocalSession.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val profile = session.profile ?: return
    var step by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var region by remember { mutableStateOf(profile.region) }
    var currency by remember { mutableStateOf(profile.currency_preference) }
    var incomePattern by remember { mutableStateOf(profile.income_pattern ?: "not_sure") }
    var accountName by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf("savings") }
    var institution by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var goalName by remember { mutableStateOf("") }
    var goalType by remember { mutableStateOf("emergency_fund") }
    var goalTarget by remember { mutableStateOf("") }
    var goalDeadline by remember { mutableStateOf<String?>(null) }

    fun run(block: suspend () -> Unit) {
        scope.launch { saving = true; messenger.attempt(block); saving = false }
    }

    suspend fun persist(completed: Boolean) {
        val saved: Profile = session.api.put("/profile", buildJsonObject {
            put("currency_preference", currency)
            put("region", region)
            put("income_pattern", incomePattern)
            put("onboarding_completed", completed)
        })
        session.replaceProfile(saved)
    }

    LedgerCard {
        Row {
            Column(Modifier.weight(1f)) {
                Text("Set up Ledger for you", style = MaterialTheme.typography.titleMedium)
                Text("Step ${step + 1} of ${STEPS.size} · Optional steps can be skipped", style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            STEPS.indices.forEach { index ->
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (index <= step) LedgerColors.Primary else LedgerColors.Surface2))
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                0 -> {
                    Text(STEPS[0], style = MaterialTheme.typography.titleSmall)
                    Text("Choose your region, display currency and income pattern. Ledger keeps each record's own currency and converts what it shows using reference rates.",
                        style = MaterialTheme.typography.bodySmall)
                    SelectField("Country or region", REGIONS, region, { region = it })
                    SelectField("Currency used for your records", CURRENCIES.map { it to it }, currency, { currency = it })
                    SelectField("How predictable is your income?", INCOME_PATTERNS, incomePattern, { incomePattern = it })
                    PrimaryButton("Continue", busy = saving, onClick = { run { persist(false); step = 1 } }, modifier = Modifier.fillMaxWidth())
                }
                1 -> if (session.accounts.isNotEmpty()) {
                    Text("Your account is ready", style = MaterialTheme.typography.titleSmall)
                    Text("You can import a statement and connect transactions to an account later.", style = MaterialTheme.typography.bodySmall)
                    PrimaryButton("Continue", onClick = { step = 2 }, modifier = Modifier.fillMaxWidth())
                } else {
                    Text("Add an account (optional)", style = MaterialTheme.typography.titleSmall)
                    Text("A starting balance is a snapshot, not a transaction. You can reconcile it with a bank balance later.",
                        style = MaterialTheme.typography.bodySmall)
                    Field("Account name", accountName, { accountName = it.take(128) }, placeholder = "e.g. Main savings")
                    SelectField("Type", ACCOUNT_TYPES, accountType, { accountType = it })
                    Field("Bank or institution (optional)", institution, { institution = it.take(128) })
                    AmountField("Current balance", balance, { balance = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton("Save account", busy = saving, enabled = accountName.isNotBlank(), modifier = Modifier.weight(1f), onClick = {
                            run {
                                session.api.post<kotlinx.serialization.json.JsonObject>("/accounts", AccountInput(
                                    name = accountName.trim(), account_type = accountType, institution = institution.ifBlank { null },
                                    balance = balance.replace(",", "").toBigDecimalOrNull() ?: BigDecimal.ZERO, currency = currency,
                                ))
                                session.refreshAccounts()
                                messenger.show("Account added")
                                step = 2
                            }
                        })
                        SecondaryButton("Skip", onClick = { step = 2 })
                    }
                }
                2 -> {
                    Text("Choose one goal (optional)", style = MaterialTheme.typography.titleSmall)
                    Text("A goal gives your money picture a purpose. You can add a target and deadline later too.", style = MaterialTheme.typography.bodySmall)
                    Field("Goal", goalName, { goalName = it.take(128) }, placeholder = "e.g. Emergency fund")
                    SelectField("Type", GOAL_TYPES, goalType, { goalType = it })
                    AmountField("Target amount", goalTarget, { goalTarget = it })
                    DateField("Deadline (optional)", goalDeadline, { goalDeadline = it }, clearable = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton("Save goal", busy = saving, enabled = goalName.isNotBlank() && parseAmount(goalTarget) != null,
                            modifier = Modifier.weight(1f), onClick = {
                                run {
                                    session.api.post<kotlinx.serialization.json.JsonObject>("/goals", GoalInput(
                                        name = goalName.trim(), goal_type = goalType, target_amount = parseAmount(goalTarget)!!,
                                        current_amount = BigDecimal.ZERO, deadline = goalDeadline,
                                    ))
                                    messenger.show("Goal created")
                                    step = 3
                                }
                            })
                        SecondaryButton("Skip", onClick = { step = 3 })
                    }
                }
                else -> {
                    Text("Start with the data you have", style = MaterialTheme.typography.titleSmall)
                    Text("Add a transaction, turn on bank SMS import, or import a statement. Ledger shows how much history it has before drawing conclusions.",
                        style = MaterialTheme.typography.bodySmall)
                    PrimaryButton("Add or import activity", busy = saving, modifier = Modifier.fillMaxWidth(), onClick = {
                        run { persist(true); onAddActivity() }
                    })
                    SecondaryButton("Finish", onClick = { run { persist(true) } }, modifier = Modifier.fillMaxWidth())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) SecondaryButton("Back", onClick = { step -= 1 })
                Spacer(Modifier.weight(1f))
                SecondaryButton("Skip setup", onClick = { run { persist(true) } }, color = LedgerColors.TextSecondary)
            }
        }
    }
}
