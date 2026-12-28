package at.linuxio.noteket.logic

import at.linuxio.noteket.phone.Locale
import at.linuxio.noteket.phone.currencyDigits
import at.linuxio.noteket.phone.currencySign
import at.linuxio.noteket.phone.decimal
import at.linuxio.noteket.phone.phoneLocale
import kotlin.math.abs
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char

// How days, numbers and money are written and read. The app speaks English; numbers follow the phone.

private val dayFormat = LocalDate.Format { day(Padding.NONE); char(' '); monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); year() }
private val shortFormat = LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED); char(' '); day(Padding.NONE); char(' '); monthName(MonthNames.ENGLISH_ABBREVIATED) }
private val monthFormat = LocalDate.Format { monthName(MonthNames.ENGLISH_FULL); char(' '); year() }

fun LocalDate.text(): String = format(dayFormat)
fun LocalDate.month(): String = format(monthFormat)
fun LocalTime.text(): String = "${two(hour)}:${two(minute)}"
private fun two(n: Int) = "$n".padStart(2, '0')

/** "January", "Jan", "Monday", "Mon". */
val Month.full get() = MonthNames.ENGLISH_FULL.names[ordinal]
val Month.short get() = MonthNames.ENGLISH_ABBREVIATED.names[ordinal]
val DayOfWeek.full get() = DayOfWeekNames.ENGLISH_FULL.names[ordinal]
val DayOfWeek.short get() = DayOfWeekNames.ENGLISH_ABBREVIATED.names[ordinal]

private val dayMonth = LocalDate.Format { day(Padding.NONE); char(' '); monthName(MonthNames.ENGLISH_ABBREVIATED) }
fun LocalDate.inYear(): String = format(dayMonth)
fun LocalDate.inYears(): String = "${month.short} ${two(year % 100)}"

fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"
fun count(n: Long, one: String, many: String = one + "s") = count(n.toInt(), one, many)

/** "Today", "Tomorrow", "Thu 31 Dec", or with the year if it is another one. */
fun LocalDate.near(today: LocalDate): String = when (daysBetween(today, this)) {
    0L -> "Today"
    1L -> "Tomorrow"
    -1L -> "Yesterday"
    else -> if (year == today.year || abs(daysBetween(today, this)) < 90) format(shortFormat) else text()
}

fun LocalDateTime.near(today: LocalDate) = "${toLocalDate().near(today)} at ${toLocalTime().text()}"

/** "in 3 days", "5 weeks ago". */
fun LocalDate.away(today: LocalDate): String {
    val days = daysBetween(today, this)
    val n = abs(days)
    if (n == 0L) return "today"
    if (n == 1L) return if (days > 0) "tomorrow" else "yesterday"
    val (first, second) = if (days > 0) today to this else this to today
    val months = monthsBetween(first, second)
    val long = when {
        n < 14 -> count(n, "day")
        months < 2 -> count(n / 7, "week")
        months < 24 -> count(months, "month")
        else -> count(yearsBetween(first, second), "year")
    }
    return if (days > 0) "in $long" else "$long ago"
}

/** At most so many digits after the point, and no zeros that say nothing. */
fun number(value: Double, digits: Int = 2, locale: Locale = phoneLocale()): String {
    val text = decimal(value, 0, digits, locale)
    return if (text == "-0") "0" else text
}

/** Digits and signs as other scripts write them, "٤٫٣٥", as those that are read here: a field shows numbers like the phone does. */
private fun latin(text: String) = text.map { c ->
    c.digitToIntOrNull()?.digitToChar() ?: when (c) {
        '٫' -> ','
        '٬', '’' -> '\''
        else -> c
    }
}.joinToString("")

/** Reads "4,35" and "4.35" alike: a thousands separator makes no sense for anything measured here. */
fun readNumber(text: String): Double? {
    val clean = latin(text).trim().replace(" ", "").replace(',', '.')
    if (!Regex("\\d{1,7}(\\.\\d{0,4})?|\\.\\d{1,4}").matches(clean)) return null
    return clean.toDoubleOrNull()
}

fun digits(currency: String) = currencyDigits(currency) ?: 2

fun money(cents: Long, currency: String, locale: Locale = phoneLocale()): String {
    val digits = digits(currency)
    return decimal(cents, digits, digits, true, locale) + " " + currencySign(currency, locale)
}

/** The same without cents if there are none, for an axis. */
fun moneyShort(cents: Long, currency: String, locale: Locale = phoneLocale()): String {
    val digits = digits(currency)
    return if (cents % one(digits) != 0L) money(cents, currency, locale) else decimal(cents, digits, 0, true, locale) + " " + currencySign(currency, locale)
}

/** How many of the smallest unit make a whole one. */
private fun one(digits: Int): Long {
    var one = 1L
    repeat(digits) { one *= 10 }
    return one
}

/** What stands in a field where money is typed. */
fun moneyField(cents: Long, currency: String, locale: Locale = phoneLocale()): String {
    val digits = digits(currency)
    return decimal(cents, digits, if (cents % one(digits) == 0L) 0 else digits, false, locale)
}

/** Reads "1.250,50", "1,250.50", "85" and "12,5". Three digits after a single separator mean thousands, except where money has three of them: "1.250" dinars. */
fun readMoney(text: String, currency: String): Long? {
    val digits = digits(currency)
    val clean = latin(text).filterNot { it.isWhitespace() || it == '\'' || it == '€' || it == '$' || it == '£' }
    if (clean.isEmpty() || clean.any { !it.isDigit() && it != '.' && it != ',' }) return null
    val at = clean.indexOfLast { it == '.' || it == ',' }
    val both = '.' in clean && ',' in clean
    val again = at >= 0 && clean.count { it == clean[at] } > 1
    val decimal = at >= 0 && !again && (both || clean.length - at - 1 <= maxOf(2, digits))
    val whole = (if (decimal) clean.substring(0, at) else clean).filter(Char::isDigit).ifEmpty { "0" }
    val part = if (decimal) clean.substring(at + 1) else ""
    if (whole.length > 9) return null
    val units = (whole + part.take(digits).padEnd(digits, '0')).toLong()
    return if ((part.getOrNull(digits) ?: '0') >= '5') units + 1 else units
}

/** Joins what there is. */
fun parts(vararg all: String?, by: String = "  ·  ") = all.filterNot { it.isNullOrBlank() }.joinToString(by)
