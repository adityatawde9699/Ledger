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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.automirrored.outlined.Send
import app.ledger.ui.Screen
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

private val SUGGESTIONS = listOf(
    "Where am I overspending most?", "How can I save more this month?", "Am I on track with my budgets?",
    "Which subscriptions should I cut?", "Give me a monthly spending summary", "What's my biggest expense category?",
)
private val MODES = listOf("quick" to "Quick answer", "math" to "Show the math", "plan" to "Plan with me")
private val ACTION_TYPES = setOf("review_evidence", "review_accounts", "add_or_import", "enable_cloud_ai", "review_budgets", "review_goals")

private class Message(val role: String, text: String = "", meta: JsonObject? = null) {
    var text by mutableStateOf(text)
    var meta by mutableStateOf(meta)
}

/** Just enough Markdown for advisor answers: headings, bullets and **bold**. */
private fun markdown(text: String): AnnotatedString = buildAnnotatedString {
    text.lines().forEachIndexed { index, raw ->
        if (index > 0) append("\n")
        var line = raw
        val heading = line.trimStart().startsWith("#")
        if (heading) line = line.trimStart().trimStart('#').trim()
        val bullet = Regex("^\\s*[-*•]\\s+").find(line)
        if (bullet != null) { append("  •  "); line = line.substring(bullet.range.last + 1) }
        val parts = line.split("**")
        parts.forEachIndexed { i, part ->
            if (i % 2 == 1 || heading) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
        }
    }
}

@Composable
fun AdvisorScreen(onNavigate: (Screen) -> Unit, onAdd: () -> Unit) {
    val session = LocalSession.current
    val api = session.api
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<Message>() }
    var activeId by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("quick") }
    var streaming by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val completed = remember { mutableStateListOf<String>() }
    val conversations = rememberResource(Unit) { api.get<List<Conversation>>("/conversations") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    fun open(id: String) = scope.launch {
        showHistory = false
        try {
            val loaded = api.get<List<ChatMessage>>("/conversations/$id/messages")
            activeId = id
            messages.clear(); messages.addAll(loaded.map { Message(it.role, it.content) })
        } catch (e: Exception) { messenger.show(e.message ?: "Couldn't open the conversation") }
    }

    fun send() {
        val q = input.trim()
        if (q.isEmpty() || streaming) return
        input = ""
        messages.add(Message("user", q))
        val answer = Message("assistant")
        messages.add(answer)
        streaming = true
        scope.launch {
            try {
                api.stream("/advisor/stream", AdvisorQuestion(q, activeId, mode)).collect { element ->
                    val obj = element as? JsonObject
                    when {
                        obj?.s("type") == "conversation" -> if (activeId == null) { activeId = obj.s("id"); conversations.reload() }
                        obj?.s("type") == "meta" -> answer.meta = obj
                        element is JsonPrimitive -> answer.text += element.contentOrNull.orEmpty()
                        else -> answer.text += element.toString()
                    }
                }
            } catch (e: Exception) {
                if (answer.text.isEmpty()) answer.text = "Error reaching the advisor. Please try again."
                messenger.show(e.message ?: "The advisor couldn't answer")
            } finally {
                streaming = false
            }
        }
    }

    fun follow(action: JsonObject, confirm: Boolean) {
        val type = action.s("type") ?: "review_evidence"
        val ids = action.a("transaction_ids").strings()
        val key = "$type:${ids.joinToString(",")}"
        if (confirm) scope.launch {
            runCatching {
                api.postJson("/advisor/actions/complete", buildJsonObject {
                    put("action_type", if (type in ACTION_TYPES) type else "review_evidence")
                    put("transaction_ids", JsonArray(ids.map { JsonPrimitive(it) }))
                    activeId?.let { put("conversation_id", it) }
                })
            }.onSuccess { completed.add(key) }.onFailure { messenger.show(it.message ?: "") }
        }
        when (type) {
            "review_accounts" -> onNavigate(Screen.Accounts)
            "add_or_import" -> onAdd()
            "review_budgets" -> onNavigate(Screen.Budgets)
            "review_goals" -> onNavigate(Screen.Goals)
            "enable_cloud_ai" -> onNavigate(Screen.Profile)
            else -> onNavigate(Screen.Transactions)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Amadeus", style = MaterialTheme.typography.headlineMedium)
                Text("Answers draw on your own transactions", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { showHistory = true }) { Icon(Icons.Outlined.History, "Conversation history") }
            IconButton(onClick = { activeId = null; messages.clear() }, enabled = !streaming) { Icon(Icons.Outlined.Add, "New conversation") }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty()) {
                item("empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.ChatBubbleOutline, null, tint = LedgerColors.TextMuted)
                        Text("Ask a question about your money", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        Text("Ask about your spending, savings or budgets.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(SUGGESTIONS) { q ->
                    Text(q, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(LedgerColors.Surface).clickable { input = q }.padding(14.dp))
                }
            }
            itemsIndexed(messages) { index, m ->
                val mine = m.role == "user"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (mine) LedgerColors.PrimarySoft else LedgerColors.Surface).padding(12.dp)) {
                        if (!mine) Label("Amadeus", color = LedgerColors.Primary)
                        if (m.text.isEmpty() && streaming && index == messages.lastIndex) {
                            CircularProgressIndicator(Modifier.size(16.dp).padding(top = 4.dp), strokeWidth = 2.dp, color = LedgerColors.TextMuted)
                        } else Text(markdown(m.text), style = MaterialTheme.typography.bodyMedium, color = LedgerColors.Text)
                        m.meta?.let { meta -> Meta(meta, completed, ::follow) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).imePadding(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MODES.forEach { (id, label) ->
                        FilterChip(mode == id, { mode = id }, { Text(label, style = MaterialTheme.typography.labelMedium) }, enabled = !streaming,
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = LedgerColors.PrimarySoft, selectedLabelColor = LedgerColors.Primary))
                    }
                }
                OutlinedTextField(
                    input, { input = it.take(2000) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("Ask about spending, savings, budgets…", color = LedgerColors.TextMuted) },
                    enabled = !streaming, maxLines = 4, shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LedgerColors.Primary, unfocusedBorderColor = LedgerColors.BorderStrong),
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(onClick = ::send, enabled = !streaming && input.isNotBlank(), modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = LedgerColors.Primary, contentColor = LedgerColors.PrimaryInk)) {
                Icon(Icons.AutoMirrored.Outlined.Send, "Send")
            }
        }
    }

    if (showHistory) LedgerSheet("Conversations", onDismiss = { showHistory = false }) {
        when (val s = conversations.state) {
            is Load.Loading -> LoadingState()
            is Load.Failed -> ErrorState(s.message, conversations::reload)
            is Load.Ready -> {
                if (s.value.isEmpty()) Text("No conversations yet. Ask your first question!", style = MaterialTheme.typography.bodySmall)
                s.value.forEach { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open(c.id) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title ?: "Conversation", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (c.id == activeId) LedgerColors.Primary else LedgerColors.Text)
                            Text(Fmt.day(c.updated_at ?: c.created_at, year = true), style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                if (messenger.attempt { api.delete("/conversations/${c.id}") }) {
                                    conversations.update { l -> l.filter { it.id != c.id } }
                                    if (activeId == c.id) { activeId = null; messages.clear() }
                                }
                            }
                        }) { Icon(Icons.Outlined.Delete, "Delete conversation", tint = LedgerColors.TextMuted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Meta(meta: JsonObject, completed: List<String>, follow: (JsonObject, Boolean) -> Unit) {
    val small = MaterialTheme.typography.labelSmall
    Column(Modifier.padding(top = 8.dp)) {
        val evidence = meta.a("evidence").size
        if (meta.s("answer_type") == "deterministic") {
            Text("Calculated by Ledger · no AI call · $evidence evidence row${if (evidence == 1) "" else "s"}", style = small, color = LedgerColors.Positive)
        } else {
            Text("Explained by AI · " + if (meta.b("cloud_ai_configured") == true) "configured: ${meta.a("configured_providers").strings().joinToString()}" else "no cloud provider configured", style = small)
            meta.o("privacy")?.let { Text(if (it.b("cloud_ai_enabled") == true) "Cloud AI enabled for this explanation" else "Cloud AI disabled", style = small) }
        }
        meta.s("answer_mode")?.let { Text("Mode: " + when (it) { "math" -> "show the math"; "plan" -> "plan with me"; else -> "quick answer" }, style = small) }
        val count = meta.o("data_range").i("transaction_count") ?: meta.i("transaction_count")
        val start = meta.o("data_range").s("start") ?: meta.s("period_start")
        val end = meta.o("data_range").s("end") ?: meta.s("period_end")
        if (count != null) Text("Based on $count transaction${if (count == 1) "" else "s"}" + (start?.let { " · $it → $end" } ?: "") +
            (meta.s("coverage")?.let { " · $it coverage" } ?: ""), style = small)
        meta.a("warnings").strings().takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), style = small, color = LedgerColors.Warning) }
        meta.a("assumptions").strings().takeIf { it.isNotEmpty() }?.let { Text("Assumptions: " + it.joinToString(" · "), style = small) }
        meta.a("uncertainties").strings().takeIf { it.isNotEmpty() }?.let { Text("Uncertainty: " + it.joinToString(" · "), style = small) }
        val actions = meta.a("suggested_actions").objects()
        if (actions.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
            actions.forEach { a ->
                val key = "${a.s("type") ?: "action"}:${a.a("transaction_ids").strings().joinToString(",")}"
                if (key in completed) Text("Completed", style = small, color = LedgerColors.Positive, modifier = Modifier.padding(end = 12.dp, top = 8.dp))
                else LinkButton(a.s("label") ?: "Review next step", { follow(a, true) })
            }
        }
        val links = meta.a("source_links").objects()
        if (links.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Text("Source:", style = small)
            links.forEach { l -> LinkButton(l.s("label") ?: "Open evidence", { follow(l, false) }) }
        }
    }
}
