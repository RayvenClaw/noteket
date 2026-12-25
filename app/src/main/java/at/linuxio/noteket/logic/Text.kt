package at.linuxio.noteket.logic

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

// How days, numbers and money are written and read. The app speaks English; numbers follow the phone.

private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val shortFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

fun LocalDate.text(): String = format(dayFormat)
fun LocalDate.month(): String = format(monthFormat)
fun LocalTime.text(): String = format(clockFormat)

fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"
fun count(n: Long, one: String, many: String = one + "s") = count(n.toInt(), one, many)

/** "Today", "Tomorrow", "Thu 31 Dec", or with the year if it is another one. */
fun LocalDate.near(today: LocalDate): String = when (ChronoUnit.DAYS.between(today, this)) {
    0L -> "Today"
    1L -> "Tomorrow"
    -1L -> "Yesterday"
    else -> if (year == today.year || abs(ChronoUnit.DAYS.between(today, this)) < 90) format(shortFormat) else text()
}

fun LocalDateTime.near(today: LocalDate) = "${toLocalDate().near(today)} at ${toLocalTime().text()}"

/** "in 3 days", "5 weeks ago". */
fun LocalDate.away(today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, this)
    val n = abs(days)
    if (n == 0L) return "today"
    if (n == 1L) return if (days > 0) "tomorrow" else "yesterday"
    val (first, second) = if (days > 0) today to this else this to today
    val months = ChronoUnit.MONTHS.between(first, second)
    val long = when {
        n < 14 -> count(n, "day")
        months < 2 -> count(n / 7, "week")
        months < 24 -> count(months, "month")
        else -> count(ChronoUnit.YEARS.between(first, second), "year")
    }
    return if (days > 0) "in $long" else "$long ago"
}

private fun symbols(locale: Locale) = DecimalFormatSymbols.getInstance(locale)

/** Making a format is slow on a phone, and a list needs several for each row. One format must not be used by two threads at once. */
private val formats = ThreadLocal.withInitial { HashMap<Pair<String, Locale>, DecimalFormat>() }
private fun format(pattern: String, locale: Locale) =
    formats.get()!!.getOrPut(pattern to locale) { DecimalFormat(pattern, symbols(locale)).apply { roundingMode = RoundingMode.HALF_UP } }

/** At most so many digits after the point, and no zeros that say nothing. */
fun number(value: Double, digits: Int = 2, locale: Locale = Locale.getDefault()): String {
    val pattern = if (digits == 0) "0" else "0." + "#".repeat(digits)
    val text = format(pattern, locale).format(BigDecimal.valueOf(value))
    return if (text == "-0") "0" else text
}

/** Reads "4,35" and "4.35" alike: a thousands separator makes no sense for anything measured here. */
fun readNumber(text: String): Double? {
    val clean = text.trim().replace(" ", "").replace(',', '.')
    if (!Regex("\\d{1,7}(\\.\\d{0,4})?|\\.\\d{1,4}").matches(clean)) return null
    return clean.toDoubleOrNull()
}

fun digits(currency: String) = runCatching { Currency.getInstance(currency).defaultFractionDigits.coerceAtLeast(0) }.getOrDefault(2)

fun money(cents: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = digits(currency)
    val pattern = if (digits == 0) "#,##0" else "#,##0." + "0".repeat(digits)
    val sign = runCatching { Currency.getInstance(currency).getSymbol(locale) }.getOrDefault(currency)
    return format(pattern, locale).format(BigDecimal.valueOf(cents, digits)) + " " + sign
}

/** What stands in a field where money is typed. */
fun moneyField(cents: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = digits(currency)
    val plain = BigDecimal.valueOf(cents, digits)
    val pattern = if (digits == 0 || plain.stripTrailingZeros().scale() <= 0) "0" else "0." + "0".repeat(digits)
    return format(pattern, locale).format(plain)
}

/** Reads "1.250,50", "1,250.50", "85" and "12,5". Three digits after a single separator mean thousands. */
fun readMoney(text: String, currency: String): Long? {
    val digits = digits(currency)
    val clean = text.filterNot { it.isWhitespace() || it == '\'' || it == '€' || it == '$' || it == '£' }
    if (clean.isEmpty() || clean.any { !it.isDigit() && it != '.' && it != ',' }) return null
    val at = clean.indexOfLast { it == '.' || it == ',' }
    val both = '.' in clean && ',' in clean
    val again = at >= 0 && clean.count { it == clean[at] } > 1
    val decimal = at >= 0 && !again && (both || clean.length - at - 1 <= 2)
    val whole = (if (decimal) clean.substring(0, at) else clean).filter(Char::isDigit).ifEmpty { "0" }
    val part = if (decimal) clean.substring(at + 1) else ""
    if (whole.length > 9) return null
    val value = BigDecimal("$whole.${part.ifEmpty { "0" }}").setScale(digits, RoundingMode.HALF_UP)
    return value.movePointRight(digits).toLong()
}

/** Joins what there is. */
fun parts(vararg all: String?, by: String = "  ·  ") = all.filterNot { it.isNullOrBlank() }.joinToString(by)
