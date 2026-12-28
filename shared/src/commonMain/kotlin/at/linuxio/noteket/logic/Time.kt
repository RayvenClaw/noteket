package at.linuxio.noteket.logic

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearsUntil

// Days and times as one speaks of them. The clock on the wall counts here, not the zone it hangs in.

fun LocalDateTime.Companion.now() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
fun LocalDateTime.Companion.of(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) = LocalDateTime(year, month, day, hour, minute, second)
/** The time on this phone at that moment. */
fun LocalDateTime.Companion.ofMillis(millis: Long) = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
/** Seconds of this very time in Greenwich: a number for a time on the wall. */
fun LocalDateTime.Companion.ofWall(seconds: Long) = Instant.fromEpochSeconds(seconds).toLocalDateTime(TimeZone.UTC)
fun LocalDateTime.toWall(): Long = toInstant(UtcOffset.ZERO).epochSeconds
fun LocalDateTime.toMillis(): Long = toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()

fun LocalDateTime.toLocalDate(): LocalDate = date
fun LocalDateTime.toLocalTime(): LocalTime = time
private fun LocalDateTime.shift(by: Duration) = toInstant(UtcOffset.ZERO).plus(by).toLocalDateTime(TimeZone.UTC)
fun LocalDateTime.plusMinutes(n: Long) = shift(n.minutes)
fun LocalDateTime.minusMinutes(n: Long) = shift((-n).minutes)
fun LocalDateTime.plusHours(n: Long) = shift(n.hours)
fun LocalDateTime.minusHours(n: Long) = shift((-n).hours)
fun LocalDateTime.plusDays(n: Long) = LocalDateTime(date.plusDays(n), time)
fun LocalDateTime.minusDays(n: Long) = plusDays(-n)
/** Without seconds and what is smaller. */
fun LocalDateTime.minute() = LocalDateTime(date, time.minute())
fun LocalTime.minute() = LocalTime(hour, minute)
fun LocalDateTime.second() = LocalDateTime(date, LocalTime(hour, minute, second))

fun LocalDate.Companion.now() = LocalDateTime.now().date
fun LocalDate.Companion.of(year: Int, month: Int, day: Int) = LocalDate(year, month, day)
fun LocalDate.atTime(time: LocalTime) = LocalDateTime(this, time)
fun LocalDate.atTime(hour: Int, minute: Int) = LocalDateTime(this, LocalTime(hour, minute))
fun LocalDate.plusDays(n: Long) = plus(n, DateTimeUnit.DAY)
fun LocalDate.minusDays(n: Long) = minus(n, DateTimeUnit.DAY)
fun LocalDate.plusMonths(n: Long) = plus(n, DateTimeUnit.MONTH)
fun LocalDate.minusMonths(n: Long) = minus(n, DateTimeUnit.MONTH)
fun LocalDate.plusYears(n: Long) = plus(n, DateTimeUnit.YEAR)
fun LocalDate.minusYears(n: Long) = minus(n, DateTimeUnit.YEAR)
fun LocalDate.withDayOfMonth(day: Int) = LocalDate(year, month, day)
fun LocalDate.plusDays(n: Int) = plusDays(n.toLong())
fun LocalDate.minusDays(n: Int) = minusDays(n.toLong())

fun LocalTime.Companion.of(hour: Int, minute: Int, second: Int = 0) = LocalTime(hour, minute, second)
val LocalTime.Companion.MIDNIGHT get() = LocalTime(0, 0)
val LocalTime.Companion.NOON get() = LocalTime(12, 0)

fun daysBetween(from: LocalDate, to: LocalDate): Long = from.daysUntil(to).toLong()
fun monthsBetween(from: LocalDate, to: LocalDate): Long = from.monthsUntil(to).toLong()
fun yearsBetween(from: LocalDate, to: LocalDate): Long = from.yearsUntil(to).toLong()

/** The number that stands there in digits, or -1. */
private fun String.numberAt(from: Int, to: Int): Int {
    var n = 0
    for (i in from until to) n = if (this[i] in '0'..'9') n * 10 + (this[i] - '0') else return -1
    return n
}

/** A day as the database and a backup hold it. There are thousands, and "2026-12-24" needs none of what reads all that a day can look like. */
fun readDay(text: String): LocalDate {
    if (text.length == 10 && text[4] == '-' && text[7] == '-') {
        val year = text.numberAt(0, 4)
        val month = text.numberAt(5, 7)
        val day = text.numberAt(8, 10)
        if (year >= 0 && month >= 0 && day >= 0) return LocalDate(year, month, day)
    }
    return LocalDate.parse(text)
}

/** The same for a time: "08:30". */
fun readClock(text: String): LocalTime {
    if (text.length == 5 && text[2] == ':') {
        val hour = text.numberAt(0, 2)
        val minute = text.numberAt(3, 5)
        if (hour >= 0 && minute >= 0) return LocalTime(hour, minute)
    }
    return LocalTime.parse(text)
}
