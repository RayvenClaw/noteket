package at.linuxio.noteket.phone

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.time.temporal.WeekFields
import java.util.Currency

actual typealias Locale = java.util.Locale

actual fun phoneLocale(): Locale = Locale.getDefault()
actual val Locale.region: String get() = country
actual fun firstDayOfWeek() = WeekFields.of(Locale.getDefault()).firstDayOfWeek.value

actual fun currencyOf(locale: Locale): String? = runCatching { Currency.getInstance(locale).currencyCode }.getOrNull()
actual fun currencyDigits(code: String): Int? = runCatching { Currency.getInstance(code).defaultFractionDigits.coerceAtLeast(0) }.getOrNull()
actual fun currencySign(code: String, locale: Locale): String = runCatching { Currency.getInstance(code).getSymbol(locale) }.getOrDefault(code)

/** Making a format is slow on a phone, and a list needs several for each row. One format must not be used by two threads at once. */
private val formats = ThreadLocal.withInitial { HashMap<Pair<String, Locale>, DecimalFormat>() }
private fun format(pattern: String, locale: Locale) =
    formats.get()!!.getOrPut(pattern to locale) { DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale)).apply { roundingMode = RoundingMode.HALF_UP } }

private fun pattern(least: Int, most: Int, grouped: Boolean) = (if (grouped) "#,##0" else "0") + if (most == 0) "" else "." + "0".repeat(least) + "#".repeat(most - least)

actual fun decimal(value: Double, least: Int, most: Int, locale: Locale): String = format(pattern(least, most, false), locale).format(BigDecimal.valueOf(value))
actual fun decimal(units: Long, scale: Int, digits: Int, grouped: Boolean, locale: Locale): String =
    format(pattern(digits, digits, grouped), locale).format(BigDecimal.valueOf(units, scale))

actual fun decompose(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
