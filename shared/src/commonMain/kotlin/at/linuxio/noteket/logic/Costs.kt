package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plusMonth
import kotlinx.datetime.yearMonth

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
