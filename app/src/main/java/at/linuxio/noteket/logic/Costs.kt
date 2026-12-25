package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import java.time.LocalDate
import java.time.YearMonth

data class Costs(val total: Long, val kinds: List<Pair<Kind, Long>>, val pets: List<Pair<Long, Long>>, val months: List<Pair<YearMonth, Long>>)

/** What was spent from [from] to [to], both included, with every month in between. */
fun costs(entries: List<Entry>, from: LocalDate, to: LocalDate): Costs {
    val some = entries.filter { it.cost != null && it.cost > 0 && it.date in from..to }
    val byMonth = some.groupBy { YearMonth.from(it.date) }.mapValues { (_, all) -> all.sumOf { it.cost!! } }
    val months = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(to) }.map { it to (byMonth[it] ?: 0L) }
    return Costs(
        total = some.sumOf { it.cost!! },
        kinds = some.groupBy { it.kind }.map { (kind, all) -> kind to all.sumOf { it.cost!! } }.sortedByDescending { it.second },
        pets = some.groupBy { it.petId }.map { (pet, all) -> pet to all.sumOf { it.cost!! } }.sortedByDescending { it.second },
        months = months.toList(),
    )
}
