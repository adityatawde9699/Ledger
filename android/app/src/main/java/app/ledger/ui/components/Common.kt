package app.ledger.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.core.Fmt
import app.ledger.ui.theme.LedgerColors
import app.ledger.ui.theme.NumStyle
import java.math.BigDecimal

val ScreenPadding = 16.dp

@Composable
fun LedgerCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LedgerColors.Surface)
            .border(1.dp, LedgerColors.Border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** A scrolling screen with pull-to-refresh. Items go in [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenList(
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    bottomPadding: Dp = 24.dp,
    content: LazyListScope.() -> Unit,
) {
    val list = @Composable {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
    if (onRefresh != null) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) { list() }
    } else list()
}

@Composable
fun PageHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
            }
        }
        actions()
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        action?.invoke()
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = LedgerColors.TextMuted) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = modifier)
}

@Composable
fun Num(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = LedgerColors.Text,
    weight: FontWeight = FontWeight.Normal,
) {
    Text(text, style = NumStyle.copy(fontSize = size, fontWeight = weight), color = color, modifier = modifier,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null, tone: Color = LedgerColors.Text) {
    LedgerCard(modifier, padding = PaddingValues(14.dp)) {
        Label(label)
        Spacer(Modifier.height(6.dp))
        Num(value, size = 18.sp, color = tone, weight = FontWeight.Medium)
        if (sub != null) {
            Spacer(Modifier.height(2.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Signed amount: income green with "+", spending plain with "−". */
@Composable
fun Amount(value: BigDecimal, incoming: Boolean, modifier: Modifier = Modifier, size: TextUnit = 14.sp, currency: String? = null) {
    Num(
        (if (incoming) "+" else "−") + Fmt.money(value, currency),
        modifier, size = size,
        color = if (incoming) LedgerColors.Positive else LedgerColors.Text,
        weight = FontWeight.Medium,
    )
}

@Composable
fun Pill(text: String, color: Color = LedgerColors.TextSecondary, background: Color = LedgerColors.Surface2, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(999.dp)).background(background).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun CategoryDot(category: String, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(LedgerColors.category(category)))
}

enum class Tone(val fg: Color, val bg: Color, val icon: ImageVector) {
    Info(LedgerColors.Info, LedgerColors.InfoSoft, Icons.Outlined.Info),
    Warning(LedgerColors.Warning, LedgerColors.WarningSoft, Icons.Outlined.WarningAmber),
    Error(LedgerColors.Negative, LedgerColors.NegativeSoft, Icons.Outlined.ErrorOutline),
    Good(LedgerColors.Positive, LedgerColors.PositiveSoft, Icons.Outlined.Info),
}

@Composable
fun Notice(text: String, tone: Tone = Tone.Info, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(tone.bg).border(1.dp, tone.fg.copy(alpha = 0.25f), shape).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(tone.icon, null, tint = tone.fg, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.Text)
            action?.invoke()
        }
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier, label: String = "Loading") {
    Column(modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = LedgerColors.Primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    LedgerCard(modifier) {
        Text("Couldn't load this", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, border = BorderStroke(1.dp, LedgerColors.BorderStrong)) { Text("Try again") }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    LedgerCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(actionLabel, onAction)
        }
    }
}

/** Renders a [Resource]: loading, error with retry, or [content]. */
fun <T> LazyListScope.resourceItems(resource: Resource<T>, content: LazyListScope.(T) -> Unit) {
    when (val state = resource.state) {
        is Load.Loading -> item("loading") { LoadingState() }
        is Load.Failed -> item("error") { ErrorState(state.message, onRetry = { resource.reload() }) }
        is Load.Ready -> {
            resource.refreshError?.let { message -> item("refresh-error") { Notice(message, Tone.Error) } }
            content(state.value)
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = LedgerColors.Primary, contentColor = LedgerColors.PrimaryInk),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = LedgerColors.PrimaryInk, strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = LedgerColors.Text) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, LedgerColors.BorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, color: Color = LedgerColors.Primary) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** A thin progress bar; turns warning/red as it fills past 80% / 100%. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color? = null, height: Dp = 6.dp) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "progress")
    val fill = color ?: when {
        fraction >= 1f -> LedgerColors.Negative
        fraction >= 0.8f -> LedgerColors.Warning
        else -> LedgerColors.Primary
    }
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(99.dp)).background(LedgerColors.Surface2)) {
        Box(Modifier.fillMaxWidth(animated).height(height).clip(RoundedCornerShape(99.dp)).background(fill))
    }
}

@Composable
fun KeyValue(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = LedgerColors.Text) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = LedgerColors.TextSecondary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Num(value, color = valueColor)
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LedgerColors.Border))
}

fun humanize(value: String): String = value.replace('_', ' ').replaceFirstChar { it.uppercase() }
