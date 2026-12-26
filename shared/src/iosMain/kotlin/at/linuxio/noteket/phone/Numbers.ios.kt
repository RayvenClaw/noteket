package at.linuxio.noteket.phone

import platform.Foundation.NSCalendar
import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterRoundHalfUp
import platform.Foundation.NSString
import platform.Foundation.countryCode
import platform.Foundation.create
import platform.Foundation.currencyCode
import platform.Foundation.currencySymbol
import platform.Foundation.currentLocale
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.localeIdentifier
import platform.Foundation.ISOCurrencyCodes
import platform.Foundation.NSNumberFormatterCurrencyStyle

actual class Locale(val apple: NSLocale) {
    val id: String = apple.localeIdentifier
    override fun equals(other: Any?) = other is Locale && other.id == id
    override fun hashCode() = id.hashCode()
}

actual fun phoneLocale() = Locale(NSLocale.currentLocale)
actual val Locale.region: String get() = apple.countryCode.orEmpty()
/** Apple counts from Sunday, which is 1. */
actual fun firstDayOfWeek(): Int = (NSCalendar.currentCalendar.firstWeekday.toInt() + 5) % 7 + 1

actual fun currencyOf(locale: Locale): String? = locale.apple.currencyCode

private val guard = Guard()
private val formats = HashMap<String, NSNumberFormatter>()

/** Making one is slow, and a list needs several for each row. */
private fun formatted(key: String, value: NSDecimalNumber, make: NSNumberFormatter.() -> Unit): String = guard.hold {
    val format = formats.getOrPut(key) { NSNumberFormatter().apply { numberStyle = NSNumberFormatterDecimalStyle; roundingMode = NSNumberFormatterRoundHalfUp; make() } }
    format.stringFromNumber(value) ?: value.stringValue
}

private val known by lazy { NSLocale.ISOCurrencyCodes.map { it as String }.toSet() }
private val digits = HashMap<String, Int>()

actual fun currencyDigits(code: String): Int? = if (code !in known) null else guard.hold {
    digits.getOrPut(code) { NSNumberFormatter().run { numberStyle = NSNumberFormatterCurrencyStyle; currencyCode = code; maximumFractionDigits.toInt() } }
}

private val signs = HashMap<String, String>()
actual fun currencySign(code: String, locale: Locale): String = guard.hold {
    signs.getOrPut("$code ${locale.id}") { NSNumberFormatter().run { this.locale = locale.apple; numberStyle = NSNumberFormatterCurrencyStyle; currencyCode = code; currencySymbol } }
}

private fun format(value: NSDecimalNumber, least: Int, most: Int, grouped: Boolean, locale: Locale) = formatted("$least $most $grouped ${locale.id}", value) {
    this.locale = locale.apple
    minimumIntegerDigits = 1u
    minimumFractionDigits = least.toULong()
    maximumFractionDigits = most.toULong()
    usesGroupingSeparator = grouped
}

actual fun decimal(value: Double, least: Int, most: Int, locale: Locale): String = format(NSDecimalNumber(string = value.toString()), least, most, false, locale)
actual fun decimal(units: Long, scale: Int, digits: Int, grouped: Boolean, locale: Locale): String =
    format(NSDecimalNumber(string = "$units").decimalNumberByMultiplyingByPowerOf10((-scale).toShort()), digits, digits, grouped, locale)

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun decompose(text: String): String = (text as NSString).decomposedStringWithCanonicalMapping
