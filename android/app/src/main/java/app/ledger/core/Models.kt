package app.ledger.core

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import kotlinx.serialization.json.JsonObject

@Serializable
data class SessionUser(val id: String, val email: String? = null, val name: String? = null, val picture: String? = null)

@Serializable
data class NativeSession(val token: String, val expires_in: Long, val user: SessionUser)

@Serializable
data class Profile(
    val id: String,
    val email: String? = null,
    val display_name: String? = null,
    val avatar_url: String? = null,
    val currency_preference: String = "INR",
    val region: String = "IN",
    val income_pattern: String? = null,
    val pay_cycle: String = "monthly",
    val risk_comfort: String = "not_sure",
    val household_mode: String = "individual",
    val recurring_tolerance: String = "standard",
    val onboarding_completed: Boolean = false,
    val cloud_ai_enabled: Boolean = false,
    val insight_frequency: String = "important",
    val quiet_hours_start: Int = 22,
    val quiet_hours_end: Int = 7,
    val proactive_daily_cap: Int = 3,
    val obligations_reviewed_at: String? = null,
    val created_at: String? = null,
)

@Serializable
data class ProfileStats(
    val total_transactions: Int = 0,
    val total_income: Money = BigDecimal.ZERO,
    val total_expenses: Money = BigDecimal.ZERO,
    val net_balance: Money = BigDecimal.ZERO,
    val accounts_count: Int = 0,
    val budgets_count: Int = 0,
)

@Serializable
data class Account(
    val id: String,
    val name: String,
    val account_type: String,
    val institution: String? = null,
    val balance: Money = BigDecimal.ZERO,
    val currency: String = "INR",
    val credit_limit: Money? = null,
    val minimum_payment: Money? = null,
    val payment_due_date: String? = null,
    val is_active: Boolean = true,
    val last_reconciled_at: String? = null,
    val last_reconciled_balance: Money? = null,
    val reconciliation_note: String? = null,
)

@Serializable
data class AccountInput(
    val name: String,
    val account_type: String,
    val institution: String? = null,
    val balance: Money = BigDecimal.ZERO,
    val currency: String = "INR",
    val credit_limit: Money? = null,
    val minimum_payment: Money? = null,
    val payment_due_date: String? = null,
)

@Serializable
data class Transaction(
    val id: String,
    val date: String,
    val type: String,
    val status: String = "posted",
    val category: String,
    val amount: Money,
    val description: String,
    val merchant_normalized: String? = null,
    val source: String = "cash",
    val source_ref: String? = null,
    val confidence: Double? = null,
    val account_id: String? = null,
    val tags: String? = null,
    val notes: String? = null,
    val running_balance: Money? = null,
    val created_at: String? = null,
) {
    val title: String get() = merchant_normalized?.takeIf { it.isNotBlank() } ?: description
    val isIncoming: Boolean get() = type == "income" || type == "refund" || type == "reimbursement"
}

@Serializable
data class TransactionInput(
    val date: String,
    val type: String,
    val status: String = "posted",
    val category: String,
    val amount: Money,
    val description: String,
    val source: String = "cash",
    val source_ref: String? = null,
    val account_id: String? = null,
    val tags: String? = null,
    val notes: String? = null,
)

@Serializable
data class TransactionPage(
    val items: List<Transaction> = emptyList(),
    val next_cursor: String? = null,
    val has_more: Boolean = false,
)

@Serializable
data class SplitLine(val category: String, val amount: Money)

@Serializable
data class SplitInput(
    val date: String,
    val status: String = "posted",
    val amount: Money,
    val description: String,
    val account_id: String? = null,
    val client_request_id: String? = null,
    val lines: List<SplitLine>,
)

@Serializable
data class SplitResult(val group_id: String, val items: List<Transaction>)

@Serializable
data class Category(
    val id: String,
    val name: String,
    val kind: String = "expense",
    val reporting_group: String = "Other",
    val is_active: Boolean = true,
    val is_custom: Boolean = false,
)

@Serializable
data class CategoryInput(val name: String, val kind: String, val reporting_group: String = "Other")

@Serializable
data class Budget(
    val id: String = "",
    val category: String,
    val monthly_limit: Money,
    val strategy: String = "manual",
    val updated_at: String? = null,
)

@Serializable
data class BudgetInput(val category: String, val monthly_limit: Money, val strategy: String = "manual")

@Serializable
data class Goal(
    val id: String,
    val name: String,
    val goal_type: String = "custom",
    val target_amount: Money,
    val current_amount: Money = BigDecimal.ZERO,
    val deadline: String? = null,
    val status: String = "active",
)

@Serializable
data class GoalInput(
    val name: String,
    val goal_type: String,
    val target_amount: Money,
    val current_amount: Money,
    val deadline: String? = null,
    val status: String = "active",
)

@Serializable
data class ImportJob(
    val id: String,
    val status: String,
    val file_name: String,
    val total_rows: Int? = null,
    val processed_rows: Int = 0,
    val cancel_requested: Boolean = false,
    val row_count: Int? = null,
    val error_message: String? = null,
    val can_retry: Boolean = false,
    val created_at: String? = null,
)

@Serializable
data class Conversation(val id: String, val title: String? = null, val created_at: String? = null, val updated_at: String? = null)

@Serializable
data class ChatMessage(val id: String, val role: String, val content: String, val created_at: String? = null)

@Serializable
data class AuditEntry(
    val id: String,
    val action: String,
    val resource_type: String,
    val resource_id: String? = null,
    val details: String? = null,
    val ip_address: String? = null,
    val created_at: String,
)

@Serializable
data class Portfolio(val id: String, val name: String, val portfolio_type: String, val created_at: String? = null)

@Serializable
data class PortfolioInput(val name: String, val portfolio_type: String)

@Serializable
data class Holding(
    val id: String,
    val portfolio_id: String,
    val symbol: String,
    val name: String,
    val quantity: Money,
    val buy_price: Money,
    val current_price: Money = BigDecimal.ZERO,
    val asset_type: String,
    val purchase_date: String? = null,
    val notes: String? = null,
)

@Serializable
data class HoldingInput(
    val symbol: String,
    val name: String,
    val quantity: Money,
    val buy_price: Money,
    val current_price: Money,
    val asset_type: String,
    val purchase_date: String? = null,
    val notes: String? = null,
)

@Serializable
data class RecurringRule(
    val id: String,
    val description: String,
    val category: String,
    val cadence: String,
    val average_amount: Money,
    val minimum_amount: Money,
    val maximum_amount: Money,
    val next_expected: String? = null,
    val confidence: Double = 0.0,
    val status: String = "active",
    val confirmed: Boolean = false,
)

@Serializable
data class RecurringInput(
    val description: String,
    val category: String,
    val cadence: String,
    val average_amount: Money,
    val minimum_amount: Money,
    val maximum_amount: Money,
    val next_expected: String? = null,
    val confidence: Double = 1.0,
    val status: String = "active",
    val confirmed: Boolean = true,
)

@Serializable
data class MerchantAlias(val id: String, val alias_key: String, val canonical: String)

@Serializable
data class MerchantAliasInput(val alias: String, val canonical: String)

@Serializable
data class AppNotification(
    val id: String,
    val text: String = "",
    val kind: String = "insight",
    val read: Boolean = false,
    val created_at: String? = null,
)

@Serializable
data class Rates(val base: String, val rates: Map<String, Double> = emptyMap(), val date: String? = null)

@Serializable
data class ReceiptScan(
    val description: String,
    val amount: Money,
    val category: String,
    val date: String,
    val type: String = "expense",
    val merchant_normalized: String? = null,
    val confidence: Double? = null,
)

@Serializable
data class StatementPreview(
    val file_name: String,
    val row_count: Int = 0,
    val duplicate_count: Int = 0,
    val preview: List<JsonObject> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
data class SmsMessages(val messages: List<String>)

@Serializable
data class CredentialBody(val credential: String)

@Serializable
data class AdvisorQuestion(val question: String, val conversation_id: String? = null, val answer_mode: String = "quick")

@Serializable
data class InsightFeedback(val insight_id: String, val feedback: String, val note: String? = null)

