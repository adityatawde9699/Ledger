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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import app.ledger.LedgerApp
import app.ledger.ui.Screen
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream

private val PAY_CYCLES = listOf("weekly" to "Weekly", "biweekly" to "Every two weeks", "monthly" to "Monthly", "irregular" to "Irregular")
private val RISK = listOf("conservative" to "Prefer lower volatility", "balanced" to "Balanced", "aggressive" to "Comfortable with volatility", "not_sure" to "Not sure yet")
private val HOUSEHOLD = listOf("individual" to "Just me", "shared" to "Shared household")
private val TOLERANCE = listOf("strict" to "Strict", "standard" to "Standard", "flexible" to "Flexible")
private val FREQUENCY = listOf("off" to "Off", "important" to "Important only", "daily" to "All available")
private val HOURS = (0..23).map { "$it" to String.format("%02d:00", it) }

/** Shrinks a picked photo to a 512 px JPEG data URL, well under the server's 2 MB limit. */
private fun avatarDataUrl(bytes: ByteArray): String? {
    val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val scale = 512f / maxOf(source.width, source.height)
    val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt(), (source.height * scale).toInt(), true) else source
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

@Composable
fun ProfileScreen(onNavigate: (Screen) -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val profile = session.profile ?: return
    val stats = rememberResource(session.dataVersion) { api.get<ProfileStats>("/profile/stats") }
    val aliases = rememberResource(Unit) { api.get<List<MerchantAlias>>("/merchant-aliases") }
    val retention = rememberResource(Unit) { runCatching { api.json("/privacy/retention").obj().i("ai_conversation_days") }.getOrNull() }

    var name by remember(profile) { mutableStateOf(profile.display_name.orEmpty()) }
    var currency by remember(profile) { mutableStateOf(profile.currency_preference) }
    var region by remember(profile) { mutableStateOf(profile.region) }
    var income by remember(profile) { mutableStateOf(profile.income_pattern ?: "not_sure") }
    var payCycle by remember(profile) { mutableStateOf(profile.pay_cycle) }
    var risk by remember(profile) { mutableStateOf(profile.risk_comfort) }
    var household by remember(profile) { mutableStateOf(profile.household_mode) }
    var tolerance by remember(profile) { mutableStateOf(profile.recurring_tolerance) }
    var cloudAi by remember(profile) { mutableStateOf(profile.cloud_ai_enabled) }
    var frequency by remember(profile) { mutableStateOf(profile.insight_frequency) }
    var quietStart by remember(profile) { mutableStateOf(profile.quiet_hours_start.toString()) }
    var quietEnd by remember(profile) { mutableStateOf(profile.quiet_hours_end.toString()) }
    var cap by remember(profile) { mutableStateOf(profile.proactive_daily_cap.toString()) }
    var saving by remember { mutableStateOf(false) }
    var categoryName by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var canonical by remember { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val saver = rememberFileSaver("application/json")

    val changed = name != profile.display_name.orEmpty() || currency != profile.currency_preference || region != profile.region ||
        income != (profile.income_pattern ?: "not_sure") || payCycle != profile.pay_cycle || risk != profile.risk_comfort ||
        household != profile.household_mode || tolerance != profile.recurring_tolerance || cloudAi != profile.cloud_ai_enabled ||
        frequency != profile.insight_frequency || quietStart != profile.quiet_hours_start.toString() ||
        quietEnd != profile.quiet_hours_end.toString() || cap != profile.proactive_daily_cap.toString()

    suspend fun put(body: JsonObject): Boolean = messenger.attempt {
        val updated = api.put<Profile>("/profile", body)
        session.replaceProfile(updated)
    }

    val pickPhoto = rememberReceiptPicker { bytes, _ ->
        scope.launch {
            val url = avatarDataUrl(bytes)
            if (url == null) messenger.show("Please select an image file")
            else if (put(buildJsonObject { put("avatar_url", url) })) messenger.show("Profile photo updated")
        }
    }

    ScreenList(refreshing = stats.refreshing, onRefresh = { stats.reload(); aliases.reload() }) {
        item("me") {
            LedgerCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile.display_name ?: profile.email, profile.avatar_url, 64.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.display_name ?: "Your profile", style = MaterialTheme.typography.titleMedium)
                        profile.email?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        profile.created_at?.let { Text("Member since ${Fmt.day(it, year = true)}", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                LinkButton("Change photo", pickPhoto)
            }
        }
        resourceItems(stats) { s ->
            item("stats") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("Transactions", s.total_transactions.toString(), Modifier.weight(1f))
                        StatTile("Accounts", s.accounts_count.toString(), Modifier.weight(1f))
                        StatTile("Budgets", s.budgets_count.toString(), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("Income", Fmt.compact(s.total_income), Modifier.weight(1f), tone = LedgerColors.Positive)
                        StatTile("Spending", Fmt.compact(s.total_expenses), Modifier.weight(1f))
                        StatTile("Net", Fmt.compact(s.net_balance), Modifier.weight(1f))
                    }
                }
            }
        }
        item("settings") {
            LedgerCard {
                SectionHeader("Settings")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Field("Display name", name, { name = it.take(100) })
                    SelectField("Currency for your records", CURRENCIES.map { it to it }, currency, { currency = it })
                    SelectField("Country or region", REGIONS, region, { region = it })
                    SelectField("How predictable is your income?", INCOME_PATTERNS, income, { income = it })
                    SelectField("Pay cycle", PAY_CYCLES, payCycle, { payCycle = it })
                    SelectField("Investment risk comfort", RISK, risk, { risk = it })
                    SelectField("Household", HOUSEHOLD, household, { household = it })
                    SelectField("Recurring detection tolerance", TOLERANCE, tolerance, { tolerance = it })
                    SelectField("Proactive insights", FREQUENCY, frequency, { frequency = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectField("Quiet from", HOURS, quietStart, { quietStart = it }, Modifier.weight(1f))
                        SelectField("Quiet until", HOURS, quietEnd, { quietEnd = it }, Modifier.weight(1f))
                    }
                    SelectField("Insights per day (max)", (0..20).map { "$it" to "$it" }, cap, { cap = it })
                    SwitchRow("Cloud AI explanations", cloudAi, { cloudAi = it },
                        description = "Lets Amadeus send summaries of your data to a configured AI provider. Calculations stay on Ledger's server either way.")
                    PrimaryButton("Save changes", busy = saving, enabled = changed, modifier = Modifier.fillMaxWidth(), onClick = {
                        scope.launch {
                            saving = true
                            val ok = put(buildJsonObject {
                                put("display_name", name.trim().ifBlank { null }); put("currency_preference", currency); put("region", region)
                                put("income_pattern", income); put("pay_cycle", payCycle); put("risk_comfort", risk); put("household_mode", household)
                                put("recurring_tolerance", tolerance); put("cloud_ai_enabled", cloudAi); put("insight_frequency", frequency)
                                put("quiet_hours_start", quietStart.toInt()); put("quiet_hours_end", quietEnd.toInt()); put("proactive_daily_cap", cap.toInt())
                            })
                            if (ok) { messenger.show("Profile updated"); session.load() } else currency = profile.currency_preference
                            saving = false
                        }
                    })
                }
            }
        }
        item("categories") {
            LedgerCard {
                SectionHeader("Your categories")
                Text("Add categories of your own. They appear in quick add, budgets and filters.", style = MaterialTheme.typography.bodySmall)
                session.categories.filter { it.is_custom }.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryDot(c.name); Spacer(Modifier.width(8.dp))
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            scope.launch { if (messenger.attempt { api.delete("/categories/${c.id}") }) session.refreshCategories() }
                        }) { Icon(Icons.Outlined.Delete, "Remove ${c.name}", tint = LedgerColors.TextMuted) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Field("New category", categoryName, { categoryName = it.take(60) }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    SecondaryButton("Add", {
                        scope.launch {
                            if (messenger.attempt { api.post<Category>("/categories", CategoryInput(categoryName.trim(), "expense")) }) {
                                categoryName = ""; messenger.show("Category added"); session.refreshCategories()
                            }
                        }
                    }, enabled = categoryName.isNotBlank())
                }
            }
        }
        item("aliases") {
            LedgerCard {
                SectionHeader("Merchant names")
                Text("Teach Ledger that a bank's label means a merchant you recognise, e.g. AMZN MKTP → Amazon.", style = MaterialTheme.typography.bodySmall)
                aliases.value.orEmpty().forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${a.alias_key} → ${a.canonical}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = {
                            scope.launch { if (messenger.attempt { api.delete("/merchant-aliases/${a.id}") }) aliases.update { l -> l.filter { it.id != a.id } } }
                        }) { Icon(Icons.Outlined.Delete, "Remove alias ${a.alias_key}", tint = LedgerColors.TextMuted) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Field("Bank label", alias, { alias = it.take(120) })
                    Field("Merchant name", canonical, { canonical = it.take(120) })
                    SecondaryButton("Save alias", {
                        scope.launch {
                            if (messenger.attempt {
                                    val saved = api.post<MerchantAlias>("/merchant-aliases", MerchantAliasInput(alias.trim(), canonical.trim()))
                                    aliases.update { l -> l.filter { it.id != saved.id } + saved }
                                }) { alias = ""; canonical = ""; messenger.show("Merchant alias saved") }
                        }
                    }, enabled = alias.isNotBlank() && canonical.isNotBlank())
                }
            }
        }
        item("phone") {
            LedgerCard(onClick = { onNavigate(Screen.Sms) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Sms, null, tint = LedgerColors.TextSecondary); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("SMS import", style = MaterialTheme.typography.titleSmall)
                        Text(if (LedgerApp.instance.sms.enabled) "On · bank messages are picked up as they arrive" else "Off", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = LedgerColors.TextMuted)
                }
            }
        }
        item("privacy") {
            LedgerCard {
                SectionHeader("Privacy and your data")
                Text("Export a portable copy of your profile, accounts, transactions, receipts, goals, investments, conversations and category corrections. Uploaded statement files are never included." +
                    (retention.value?.let { " AI conversations are kept for $it days." } ?: ""), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 6.dp))
                SecondaryButton(if (exporting) "Preparing…" else "Download all my data", {
                    scope.launch {
                        exporting = true
                        try { val (bytes, file) = api.download("/export/full"); saver.save(file ?: "ledger_full_export.json", bytes) }
                        catch (e: Exception) { messenger.show(e.message ?: "Could not prepare your data export") }
                        exporting = false
                    }
                }, Modifier.fillMaxWidth(), enabled = !exporting)
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Delete all my Ledger data", { confirmDelete = true }, Modifier.fillMaxWidth(), color = LedgerColors.Negative)
            }
        }
        item("signout") { SecondaryButton("Sign out", { confirmSignOut = true }, Modifier.fillMaxWidth()) }
        item("version") {
            Text("Ledger for Android ${app.ledger.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }

    if (confirmSignOut) ConfirmDialog("Sign out?", "Unsynced entries saved on this phone stay here until you sign in again.", "Sign out",
        onDismiss = { confirmSignOut = false }, onConfirm = { scope.launch { LedgerApp.instance.auth.signOut() } })
    if (confirmDelete) TypedConfirmDialog(
        "Delete all your data?",
        "This permanently deletes your transactions, accounts, budgets, goals, investments, receipts and conversations from Ledger. It can't be undone. Type DELETE to confirm.",
        "DELETE", "Delete everything",
        onDismiss = { confirmDelete = false },
        onConfirm = {
            scope.launch {
                if (messenger.attempt {
                        api.request("DELETE", "/profile/data", api.jsonBody(buildJsonObject { put("confirmation", "DELETE") }))
                    }) {
                    messenger.show("Your Ledger data was permanently deleted")
                    LedgerApp.instance.auth.signOut()
                }
            }
        },
    )
}
