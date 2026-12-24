package app.ledger.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.ledger.core.Account
import app.ledger.core.Api
import app.ledger.core.Category
import app.ledger.core.Fmt
import app.ledger.core.Profile
import app.ledger.core.Rates

/**
 * What every signed-in screen shares: the profile, accounts and categories, plus a
 * counter that bumps whenever transactions change so open screens can refresh.
 */
class LedgerSession(val api: Api) {
    var profile by mutableStateOf<Profile?>(null)
        private set
    var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    var categories by mutableStateOf<List<Category>>(emptyList())
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    /** Bumped after any change to transactions, budgets or accounts. */
    var dataVersion by mutableIntStateOf(0)
        private set

    fun changed() { dataVersion++ }

    suspend fun load() {
        try {
            val loadedProfile: Profile = api.get("/profile")
            profile = loadedProfile
            accounts = runCatching { api.get<List<Account>>("/accounts") }.getOrDefault(emptyList())
            categories = runCatching { api.get<List<Category>>("/categories") }.getOrDefault(emptyList())
            // Same rule as the web: existing accounts say which currency the records are in.
            val accountCurrency = accounts.firstOrNull()?.currency
            val record = accountCurrency ?: loadedProfile.currency_preference
            Fmt.configure(loadedProfile.currency_preference, record, loadedProfile.region)
            runCatching { api.get<Rates>("/currency/rates?base=$record") }.getOrNull()?.let(Fmt::setRates)
            loadError = null
        } catch (error: Exception) {
            loadError = error.message
        }
    }

    fun replaceProfile(updated: Profile) {
        profile = updated
        Fmt.configure(updated.currency_preference, Fmt.recordCurrency, updated.region)
    }

    suspend fun refreshAccounts() {
        accounts = runCatching { api.get<List<Account>>("/accounts") }.getOrDefault(accounts)
    }

    suspend fun refreshCategories() {
        categories = runCatching { api.get<List<Category>>("/categories") }.getOrDefault(categories)
    }

    fun expenseCategories(): List<String> =
        categories.filter { it.is_active && it.kind == "expense" }.map { it.name }.ifEmpty { DEFAULT_EXPENSE }

    fun incomeCategories(): List<String> =
        categories.filter { it.is_active && it.kind == "income" }.map { it.name }.ifEmpty { DEFAULT_INCOME }

    fun allCategories(): List<String> = (expenseCategories() + incomeCategories()).distinct()

    companion object {
        val DEFAULT_EXPENSE = listOf(
            "Housing", "Groceries", "Transport", "Dining", "Subscriptions", "Shopping", "Health", "Utilities",
            "Entertainment", "Education", "Insurance", "Investments", "Transfers", "Taxes", "Fees", "Other",
        )
        val DEFAULT_INCOME = listOf("Salary", "Freelance", "Other")
    }
}

val LocalSession = staticCompositionLocalOf<LedgerSession> { error("No session") }
