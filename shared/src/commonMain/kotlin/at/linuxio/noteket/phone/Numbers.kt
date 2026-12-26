package at.linuxio.noteket.phone

// How the phone writes numbers, which depends on its country.

expect class Locale

expect fun phoneLocale(): Locale
/** Two capital letters, or nothing. */
expect val Locale.region: String
/** 1 for Monday to 7 for Sunday. */
expect fun firstDayOfWeek(): Int

/** The three letters of the money that is used there. */
expect fun currencyOf(locale: Locale): String?
/** Digits after the point, e.g. 2; null if there is no such currency. */
expect fun currencyDigits(code: String): Int?
expect fun currencySign(code: String, locale: Locale): String

/** [value] with at least and at most so many digits after the point, a half rounded up. */
expect fun decimal(value: Double, least: Int, most: Int, locale: Locale): String
/** [units] / 10^[scale], exactly. */
expect fun decimal(units: Long, scale: Int, digits: Int, grouped: Boolean, locale: Locale): String

/** Letters and their accents apart from each other. */
expect fun decompose(text: String): String
