package app.ledger.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.core.Fmt
import app.ledger.ui.theme.LedgerColors
import java.math.BigDecimal
import kotlin.math.max

data class BarGroup(val label: String, val income: Float, val expense: Float)

@Composable
private fun rememberGrowth(key: Any?): Animatable<Float, *> {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(500)) }
    return progress
}

/** Income vs spending per period, two bars side by side. */
@Composable
fun CashFlowBars(groups: List<BarGroup>, modifier: Modifier = Modifier, height: Dp = 180.dp) {
    val progress = rememberGrowth(groups)
    val maxValue = max(1f, groups.maxOfOrNull { max(it.income, it.expense) } ?: 1f)
    Column(modifier.semantics {
        contentDescription = "Income and spending: " + groups.joinToString("; ") {
            "${it.label} in ${Fmt.compact(BigDecimal(it.income.toDouble()))}, out ${Fmt.compact(BigDecimal(it.expense.toDouble()))}"
        }
    }) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween) {
                Text(Fmt.compact(BigDecimal(maxValue.toDouble())), style = MaterialTheme.typography.labelSmall)
                Text(Fmt.compact(BigDecimal(maxValue / 2.0)), style = MaterialTheme.typography.labelSmall)
                Text("0", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.weight(1f).height(height)) {
                val gridColor = LedgerColors.Border
                for (step in 0..2) {
                    val y = size.height * step / 2f
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
                if (groups.isEmpty()) return@Canvas
                val slot = size.width / groups.size
                val barWidth = (slot * 0.32f).coerceAtMost(22.dp.toPx())
                val gap = barWidth * 0.2f
                groups.forEachIndexed { index, group ->
                    val center = slot * index + slot / 2f
                    val incomeHeight = size.height * (group.income / maxValue) * progress.value
                    val expenseHeight = size.height * (group.expense / maxValue) * progress.value
                    val radius = CornerRadius(3.dp.toPx())
                    drawRoundRect(LedgerColors.Positive, Offset(center - barWidth - gap / 2, size.height - incomeHeight),
                        Size(barWidth, incomeHeight), radius)
                    drawRoundRect(LedgerColors.TextMuted, Offset(center + gap / 2, size.height - expenseHeight),
                        Size(barWidth, expenseHeight), radius)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(40.dp))
            groups.forEach { group ->
                Text(group.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(LedgerColors.Positive, "Money in")
            LegendDot(LedgerColors.TextMuted, "Money out")
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LedgerColors.TextSecondary)
    }
}

data class Slice(val label: String, val value: Float, val color: Color)

/** Share of spending by category, with the total in the middle. */
@Composable
fun Donut(slices: List<Slice>, centerTitle: String, centerValue: String, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val progress = rememberGrowth(slices)
    val total = slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(0.0001f)
    Box(modifier.size(size).semantics {
        contentDescription = "$centerTitle $centerValue. " + slices.joinToString("; ") {
            "${it.label} ${(it.value / total * 100).toInt()}%"
        }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 18.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(LedgerColors.Surface2, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            var start = -90f
            val gapDegrees = if (slices.size > 1) 1.5f else 0f
            slices.forEach { slice ->
                val sweep = 360f * (slice.value / total) * progress.value
                if (sweep > gapDegrees) {
                    drawArc(slice.color, start, sweep - gapDegrees, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTitle, style = MaterialTheme.typography.labelSmall)
            Num(centerValue, size = 16.sp)
        }
    }
}

/** A filled line, e.g. spending per day. */
@Composable
fun AreaLine(values: List<Float>, modifier: Modifier = Modifier, color: Color = LedgerColors.Primary, height: Dp = 120.dp, description: String = "") {
    val progress = rememberGrowth(values)
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
        if (values.size < 2) return@Canvas
        val maxValue = max(1f, values.max())
        val minValue = minOf(0f, values.min())
        val span = (maxValue - minValue).coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        fun point(index: Int) = Offset(stepX * index, size.height - (values[index] - minValue) / span * size.height * progress.value)
        val line = Path().apply {
            moveTo(point(0).x, point(0).y)
            for (i in 1 until values.size) lineTo(point(i).x, point(i).y)
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (minValue < 0f) {
            val zero = size.height - (0f - minValue) / span * size.height
            drawLine(LedgerColors.BorderStrong, Offset(0f, zero), Offset(size.width, zero), 1f)
        }
    }
}
