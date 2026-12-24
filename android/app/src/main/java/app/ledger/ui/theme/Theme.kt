package app.ledger.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.R

/** The web app's graphite palette (frontend/src/styles.css :root). */
object LedgerColors {
    val BgDeep = Color(0xFF0F0F10)
    val Bg = Color(0xFF141415)
    val Surface = Color(0xFF19191B)
    val SurfaceHover = Color(0xFF1F1F21)
    val Surface2 = Color(0xFF232325)
    val Border = Color(0x14EDEDED)
    val BorderStrong = Color(0x24EDEDED)
    val Text = Color(0xFFEDEDED)
    val TextSecondary = Color(0xFFA1A1A6)
    val TextMuted = Color(0xFF85858B)
    val Primary = Color(0xFFB6E35A)
    val PrimaryInk = Color(0xFF141415)
    val PrimarySoft = Color(0x1AB6E35A)
    val Positive = Color(0xFF4CC38A)
    val Negative = Color(0xFFE5484D)
    val Warning = Color(0xFFD4A64A)
    val Info = Color(0xFF7AA2C8)
    val PositiveSoft = Color(0x1A4CC38A)
    val NegativeSoft = Color(0x1AE5484D)
    val WarningSoft = Color(0x1AD4A64A)
    val InfoSoft = Color(0x1A7AA2C8)

    val Category = mapOf(
        "Housing" to Color(0xFF7D9CC4), "Rent" to Color(0xFF7D9CC4), "Groceries" to Color(0xFF9CBF6A),
        "Transport" to Color(0xFFC9A462), "Dining" to Color(0xFFC98A7D), "Subscriptions" to Color(0xFFA28FC4),
        "Shopping" to Color(0xFFC48AA6), "Health" to Color(0xFF6FB3A6), "Utilities" to Color(0xFF8E9AA8),
        "Entertainment" to Color(0xFFC99A6E), "Education" to Color(0xFF8F96C9), "Insurance" to Color(0xFF7FB38A),
        "Investments" to Color(0xFF6FA9B8), "Transfers" to Color(0xFF9A9AA0), "Taxes" to Color(0xFFC97A7A),
        "Fees" to Color(0xFFB58AB8), "Other" to Color(0xFF74747A), "Salary" to Color(0xFF7FBF8F),
        "Freelance" to Color(0xFFB9B46A),
    )
    val Palette = listOf(
        Color(0xFFB6E35A), Color(0xFF7D9CC4), Color(0xFFC98A7D), Color(0xFFA28FC4), Color(0xFFC9A462),
        Color(0xFF6FB3A6), Color(0xFFC48AA6), Color(0xFF8F96C9), Color(0xFFC99A6E), Color(0xFF7FB38A),
        Color(0xFF6FA9B8), Color(0xFFB58AB8),
    )

    fun category(name: String): Color = Category[name] ?: palette(name)
    fun palette(key: String): Color {
        var h = 0L
        key.forEach { h = (h * 31 + it.code) and 0xFFFFFFFFL }
        return Palette[(h % Palette.size).toInt()]
    }
}

private fun plex(weight: Int) = Font(
    R.font.ibmplexsans_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val PlexSans = FontFamily(plex(400), plex(500), plex(600))
val PlexMono = FontFamily(
    Font(R.font.ibmplexmono_regular, FontWeight.Normal),
    Font(R.font.ibmplexmono_medium, FontWeight.Medium),
)

private val base = TextStyle(fontFamily = PlexSans)

val LedgerTypography = Typography(
    displaySmall = base.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp),
    headlineMedium = base.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp),
    headlineSmall = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    titleLarge = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    titleMedium = base.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    titleSmall = base.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = base.copy(fontSize = 12.sp, lineHeight = 16.sp, color = LedgerColors.TextSecondary),
    labelLarge = base.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = base.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = LedgerColors.TextMuted),
)

/** Numbers: tabular mono, as `.num` on the web. */
val NumStyle = TextStyle(fontFamily = PlexMono, color = LedgerColors.Text, fontFeatureSettings = "tnum")

private val scheme = darkColorScheme(
    primary = LedgerColors.Primary,
    onPrimary = LedgerColors.PrimaryInk,
    primaryContainer = LedgerColors.PrimarySoft,
    onPrimaryContainer = LedgerColors.Primary,
    secondary = LedgerColors.Info,
    onSecondary = LedgerColors.PrimaryInk,
    secondaryContainer = LedgerColors.Surface2,
    onSecondaryContainer = LedgerColors.Text,
    tertiary = LedgerColors.Warning,
    background = LedgerColors.Bg,
    onBackground = LedgerColors.Text,
    surface = LedgerColors.Bg,
    onSurface = LedgerColors.Text,
    surfaceVariant = LedgerColors.Surface2,
    onSurfaceVariant = LedgerColors.TextSecondary,
    surfaceContainerLowest = LedgerColors.BgDeep,
    surfaceContainerLow = LedgerColors.Surface,
    surfaceContainer = LedgerColors.Surface,
    surfaceContainerHigh = LedgerColors.SurfaceHover,
    surfaceContainerHighest = LedgerColors.Surface2,
    outline = LedgerColors.BorderStrong,
    outlineVariant = LedgerColors.Border,
    error = LedgerColors.Negative,
    onError = LedgerColors.Text,
    errorContainer = LedgerColors.NegativeSoft,
    onErrorContainer = LedgerColors.Negative,
    inverseSurface = LedgerColors.Text,
    inverseOnSurface = LedgerColors.Bg,
    scrim = Color(0xB3000000),
)

val LedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun LedgerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = LedgerTypography, shapes = LedgerShapes, content = content)
}
