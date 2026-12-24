package app.ledger.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

/**
 * Money and date formatting, matching the web app's lib.js. Amounts are stored in the
 * record currency (the accounts' currency) and shown in the profile's preferred
 * currency, converted with the cached daily rates when the two differ.
 */
object Fmt {
    private data class Settings(
        val display: String = "INR",
        val record: String = "INR",
        val region: String = "IN",
        val rates: Rates? = null,
    )

    private var settings by mutableStateOf(Settings())

    val displayCurrency: String get() = settings.display
    val recordCurrency: String get() = settings.record

    fun configure(display: String, record: String, region: String) {
        settings = settings.copy(display = display.validCurrency(), record = record.validCurrency(), region = region)
    }

    fun setRates(rates: Rates) { settings = settings.copy(rates = rates) }

    val locale: Locale get() = when (settings.region) {
        "IN" -> Locale.forLanguageTag("en-IN"); "US" -> Locale.US; "GB" -> Locale.UK
        "CA" -> Locale.CANADA; "AU" -> Locale.forLanguageTag("en-AU"); "SG" -> Locale.forLanguageTag("en-SG")
        "AE" -> Locale.forLanguageTag("en-AE"); "JP" -> Locale.JAPAN; "CH" -> Locale.forLanguageTag("de-CH")
        "CN" -> Locale.CHINA; "HK" -> Locale.forLanguageTag("zh-HK"); else -> Locale.ENGLISH
    }

    private fun convert(value: BigDecimal, source: String, target: String): BigDecimal {
        if (source == target) return value
        val rates = settings.rates ?: return value
        if (rates.base != source) return value
        val sourceRate = rates.rates[source] ?: 1.0
        val targetRate = rates.rates[target] ?: return value
        if (sourceRate == 0.0) return value
        return value.multiply(BigDecimal(targetRate / sourceRate))
    }

    private fun formatter(currency: String, compact: Boolean = false): NumberFormat =
        NumberFormat.getCurrencyInstance(locale).apply {
            this.currency = Currency.getInstance(currency)
            minimumFractionDigits = 0
            maximumFractionDigits = if (compact) 1 else 2
        }

    /** A stored amount, shown in the display currency. */
    fun money(value: BigDecimal?, currency: String? = null): String {
        val target = settings.display
        val requested = currency?.validCurrency() ?: settings.record
        val source = if (requested == target) settings.record else requested
        return formatter(target).format(convert(value ?: BigDecimal.ZERO, source, target))
    }

    fun money(value: Double?): String = money(value?.let { BigDecimal(it) })

    /** An amount already in [currency]; no conversion. */
    fun inCurrency(value: BigDecimal?, currency: String = settings.display): String =
        formatter(currency.validCurrency()).format(value ?: BigDecimal.ZERO)

    /** "₹1.2L" / "£12.3K" style, for chart axes and tight spaces. */
    fun compact(value: BigDecimal?): String {
        val converted = convert(value ?: BigDecimal.ZERO, settings.record, settings.display)
        val abs = converted.abs()
        val (divisor, suffix) = when {
            settings.region == "IN" && abs >= BigDecimal(10_000_000) -> BigDecimal(10_000_000) to "Cr"
            settings.region == "IN" && abs >= BigDecimal(100_000) -> BigDecimal(100_000) to "L"
            abs >= BigDecimal(1_000_000_000) -> BigDecimal(1_000_000_000) to "B"
            abs >= BigDecimal(1_000_000) -> BigDecimal(1_000_000) to "M"
            abs >= BigDecimal(1_000) -> BigDecimal(1_000) to "K"
            else -> BigDecimal.ONE to ""
        }
        val scaled = converted.divide(divisor, 1, RoundingMode.HALF_UP).stripTrailingZeros()
        return formatter(settings.display, compact = true).format(scaled).let { text ->
            if (suffix.isEmpty()) text else text.replace(Regex("[.,]0+(?=\\D*$)"), "") + suffix
        }
    }

    fun symbol(currency: String = settings.display): String =
        runCatching { Currency.getInstance(currency).getSymbol(locale) }.getOrDefault(currency)

    // ── Dates: "5 Nov", "Nov 2026", "1–17 Nov 2026" ─────────────────────────
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun date(iso: String?): LocalDate? = iso?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun day(iso: String?, year: Boolean = false): String {
        val d = date(iso) ?: return iso.orEmpty()
        return "${d.dayOfMonth} ${months[d.monthValue - 1]}" + if (year) " ${d.year}" else ""
    }

    fun month(iso: String?, year: Boolean = true): String {
        val parts = iso?.split("-") ?: return ""
        val y = parts.getOrNull(0) ?: return iso
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return iso
        return if (year) "${months[m - 1]} $y" else months[m - 1]
    }

    fun range(start: String?, end: String?): String {
        val a = date(start) ?: return ""
        val b = date(end) ?: return ""
        return when {
            a == b -> day(start, year = true)
            a.year == b.year && a.month == b.month -> "${a.dayOfMonth}–${b.dayOfMonth} ${months[b.monthValue - 1]} ${b.year}"
            a.year == b.year -> "${a.dayOfMonth} ${months[a.monthValue - 1]} – ${b.dayOfMonth} ${months[b.monthValue - 1]} ${b.year}"
            else -> "${day(start, true)} – ${day(end, true)}"
        }
    }

    /** Server timestamps are UTC without an offset. */
    fun dateTime(iso: String?): String {
        if (iso == null) return ""
        val instant = runCatching { OffsetDateTime.parse(iso).toInstant() }
            .getOrElse { runCatching { java.time.LocalDateTime.parse(iso).atZone(ZoneId.of("UTC")).toInstant() }.getOrNull() }
            ?: return iso
        val local = instant.atZone(ZoneId.systemDefault())
        return "${local.dayOfMonth} ${months[local.monthValue - 1]} ${local.year}, " +
            local.format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    fun today(): String = LocalDate.now().toString()

    fun percent(value: Double?, digits: Int = 0): String =
        if (value == null) "—" else "%.${digits}f%%".format(locale, value)
}

private fun String.validCurrency(): String =
    if (Regex("^[A-Z]{3}$").matches(this) && runCatching { Currency.getInstance(this) }.isSuccess) this else "INR"

fun BigDecimal?.orZero(): BigDecimal = this ?: BigDecimal.ZERO

/** Parse user-typed amounts: "1,234.50" or "1234,5". Null if not a positive number. */
fun parseAmount(text: String): BigDecimal? {
    val cleaned = text.trim().replace(" ", "").replace(Regex("[^0-9.,-]"), "")
    val normalized = if (cleaned.count { it == ',' } == 1 && !cleaned.contains('.')) cleaned.replace(',', '.')
    else cleaned.replace(",", "")
    return normalized.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }?.setScale(2, RoundingMode.HALF_UP)
}
