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
fun ImportsScreen(onAdd: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val data = rememberResource(session.dataVersion) { api.get<List<ImportJob>>("/imports/jobs") }
    // Refresh while a job is still running.
    LaunchedEffect(data.value) {
        if (data.value.orEmpty().any { it.status in setOf("queued", "processing", "pending", "running") }) {
            kotlinx.coroutines.delay(4000); data.reload()
        }
    }
    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") {
            PageHeader("Statement imports", "Uploaded statements and their progress") {
                IconButton(onClick = onAdd) { Icon(Icons.Outlined.Upload, "Import a statement", tint = LedgerColors.Primary) }
            }
        }
        resourceItems(data) { jobs ->
            if (jobs.isEmpty()) item("empty") {
                EmptyState("No statement imports yet", "Upload a CSV, Excel or PDF statement from your bank to add many transactions at once.",
                    actionLabel = "Import a statement", onAction = onAdd)
            } else item("jobs") { ImportJobsCard(jobs, onChanged = data::reload, onUploadAgain = onAdd) }
        }
    }
}
