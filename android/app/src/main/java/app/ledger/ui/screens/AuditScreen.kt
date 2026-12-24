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
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneOffset

private fun timeAgo(iso: String): String {
    val then = runCatching { LocalDateTime.parse(iso.removeSuffix("Z").take(26)).toInstant(ZoneOffset.UTC) }.getOrNull() ?: return iso
    val s = Duration.between(then, java.time.Instant.now()).seconds
    return when {
        s < 60 -> "just now"; s < 3600 -> "${s / 60}m ago"; s < 86400 -> "${s / 3600}h ago"; else -> "${s / 86400}d ago"
    }
}

@Composable
fun AuditScreen() {
    val api = LocalSession.current.api
    val data = rememberResource(Unit) { api.get<List<AuditEntry>>("/audit?limit=100") }
    ScreenList(refreshing = data.refreshing, onRefresh = data::reload) {
        item("header") { PageHeader("Audit log", "Every change to your ledger") }
        resourceItems(data) { logs ->
            if (logs.isEmpty()) item("empty") { EmptyState("No activity yet", "Actions will appear here as you use the app") }
            items(logs, key = { it.id }) { log ->
                val (icon, color) = when (log.action) {
                    "create" -> Icons.Outlined.Add to LedgerColors.Positive
                    "delete" -> Icons.Outlined.Delete to LedgerColors.Negative
                    "update" -> Icons.Outlined.Edit to LedgerColors.Primary
                    else -> Icons.Outlined.History to LedgerColors.TextMuted
                }
                LedgerCard(padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(log.action, color = color, style = MaterialTheme.typography.labelLarge); Spacer(Modifier.width(6.dp))
                                Text(humanize(log.resource_type), style = MaterialTheme.typography.bodyMedium)
                                log.resource_id?.let { Spacer(Modifier.width(6.dp)); Num(it.take(8) + "…", size = 11.sp, color = LedgerColors.TextMuted) }
                            }
                            log.details?.let { Text(if (it.length > 160) it.take(160) + "…" else it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
                        }
                        Text(timeAgo(log.created_at), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
