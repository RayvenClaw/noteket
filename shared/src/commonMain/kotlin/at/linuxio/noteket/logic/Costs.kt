package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plusMonth
import kotlinx.datetime.yearMonth
import kotlin.math.roundToLong

data class Costs(val total: Long, val kinds: List<Pair<Kind, Long>>, val pets: List<Pair<Long, Long>>, val months: List<Pair<YearMonth, Long>>)

/** What was spent from [from] to [to], both included, with every month in between. */
fun costs(entries: List<Entry>, from: LocalDate, to: LocalDate): Costs {
    val some = entries.filter { it.cost != null && it.cost > 0 && it.date in from..to }
    val byMonth = some.groupBy { it.date.yearMonth }.mapValues { (_, all) -> all.sumOf { it.cost!! } }
    val months = generateSequence(from.yearMonth) { it.plusMonth() }.takeWhile { it <= to.yearMonth }.map { it to (byMonth[it] ?: 0L) }
    return Costs(
        total = some.sumOf { it.cost!! },
        kinds = some.groupBy { it.kind }.map { (kind, all) -> kind to all.sumOf { it.cost!! } }.sortedByDescending { it.second },
        pets = some.groupBy { it.petId }.map { (pet, all) -> pet to all.sumOf { it.cost!! } }.sortedByDescending { it.second },
        months = months.toList(),
    )
}

/** What a year cost: [monthly] on average, and [before] up to the same day of the year before. Null where there is nothing to say. */
data class Pace(val monthly: Long?, val before: Long?)

/** A year that is not over counts up to [today], and one in which the writing down began from that month on. */
fun pace(entries: List<Entry>, year: Int, today: LocalDate): Pace {
    val paid = entries.filter { it.cost != null && it.cost > 0 }
    val start = LocalDate(year, 1, 1)
    val end = LocalDate(year, 12, 31).let { if (year == today.year) minOf(it, today) else it }
    fun sum(from: LocalDate, to: LocalDate) = paid.sumOf { if (it.date in from..to) it.cost!! else 0L }
    val first = paid.minOfOrNull { it.date }?.let { maxOf(start, LocalDate(it.year, it.month, 1)) }
    val days = if (first == null) 0 else first.daysUntil(end) + 1
    return Pace(
        // two months are the least that make an average
        monthly = if (days < 59) null else (sum(first!!, end) * (365.25 / 12) / days).roundToLong().takeIf { it > 0 },
        before = sum(start.minusYears(1), end.minusYears(1)).takeIf { it > 0 },
    )
}
