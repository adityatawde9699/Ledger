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

@Composable
fun ExportScreen() {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val gst = rememberResource(session.dataVersion) { runCatching { api.json("/gst/report").obj() }.getOrNull() }
    var exporting by remember { mutableStateOf<String?>(null) }
    val savers = mapOf(
        "csv" to rememberFileSaver("text/csv"),
        "json" to rememberFileSaver("application/json"),
        "tally" to rememberFileSaver("application/xml"),
        "full" to rememberFileSaver("application/json"),
    )
    fun export(fmt: String, name: String) = scope.launch {
        exporting = fmt
        try {
            val (bytes, filename) = api.download("/export/$fmt")
            savers.getValue(fmt).save(filename ?: name, bytes)
        } catch (e: Exception) { messenger.show(e.message ?: "Export failed") }
        exporting = null
    }

    ScreenList(refreshing = gst.refreshing, onRefresh = gst::reload) {
        item("header") { PageHeader("Export and GST", "Download your data or view the GST breakdown") }
        item("export") {
            LedgerCard {
                SectionHeader("Export transactions")
                Text("Download every transaction as a file. You choose where it's saved: Downloads, Drive or another app.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                listOf(
                    Triple("csv", "CSV", "Spreadsheet format") to "ledger_export.csv",
                    Triple("json", "JSON", "Developer format") to "ledger_export.json",
                    Triple("tally", "Tally XML", "Tally Prime and ERP 9") to "ledger_export.xml",
                    Triple("full", "All my data", "Profile, accounts, budgets, goals and more as JSON") to "ledger_full_export.json",
                ).forEach { (meta, file) ->
                    val (fmt, title, desc) = meta
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (fmt == "csv") Icons.Outlined.TableChart else Icons.Outlined.Description, null, tint = LedgerColors.TextSecondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(desc, style = MaterialTheme.typography.bodySmall)
                        }
                        if (exporting == fmt) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LedgerColors.Primary)
                        else IconButton(onClick = { export(fmt, file) }, enabled = exporting == null) { Icon(Icons.Outlined.Download, "Export $title") }
                    }
                }
                Text("Exports need a recent sign-in. Ledger may ask you to confirm your Google account first.", style = MaterialTheme.typography.labelSmall)
            }
        }
        item("gst-h") { SectionHeader("GST report") }
        resourceItems(gst) { report ->
            val slabs = report.a("slabs").objects()
            if (report == null || slabs.isEmpty()) {
                item("gst-empty") { EmptyState("No GST data", "Add transactions to see your GST breakdown") }
                return@resourceItems
            }
            item("gst-sum") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Base", Fmt.compact(report.n("total_base")), Modifier.weight(1f), sub = "Excl. GST")
                    StatTile("GST", Fmt.compact(report.n("total_gst")), Modifier.weight(1f), sub = "Tax paid", tone = LedgerColors.Negative)
                    StatTile("Total", Fmt.compact(report.n("total_with_gst")), Modifier.weight(1f), sub = "Incl. GST")
                }
            }
            item("gst-table") {
                LedgerCard {
                    Row { listOf("Slab" to 0.8f, "Count" to 0.7f, "Base" to 1.2f, "GST" to 1.1f).forEach { (h, w) -> Label(h, Modifier.weight(w)) } }
                    slabs.forEach { slab ->
                        Divider()
                        val rate = slab.d("rate") ?: 0.0
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill(if (rate == 0.0) "Exempt" else "${rate.toInt()}%", modifier = Modifier.weight(0.8f))
                            Num((slab.i("count") ?: 0).toString(), Modifier.weight(0.7f))
                            Num(Fmt.money(slab.n("base_total")), Modifier.weight(1.2f))
                            Num(Fmt.money(slab.n("gst_total")), Modifier.weight(1.1f))
                        }
                    }
                }
            }
        }
    }
}
