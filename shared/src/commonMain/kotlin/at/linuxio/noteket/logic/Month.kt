package at.linuxio.noteket.logic

import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/** A month as it hangs on the wall: whole weeks, which begin on the day they begin on here ([firstDay], Monday is 1). */
class Month(day: LocalDate, firstDay: Int) {
    val first = day.withDayOfMonth(1)
    val start = first.minusDays((first.dayOfWeek.isoDayNumber - firstDay + 7) % 7)
    /** As many as it takes, but never fewer than five, so that what is below moves little. */
    val weeks = if (start.plusDays(35) >= first.plusMonths(1)) 5 else 6
    val end = start.plusDays(weeks * 7 - 1)

    operator fun contains(day: LocalDate) = day.year == first.year && day.month == first.month
}

/** The days there are to choose from. Without a [from] or a [to] it is far enough for a pet and what is planned for it. */
class Choice(val from: LocalDate?, val to: LocalDate?, today: LocalDate) {
    val years = (from?.year ?: minOf(1970, to?.year ?: 1970)).let { it..maxOf(it, to?.year ?: (today.year + 30)) }

    operator fun contains(day: LocalDate) = (from == null || day >= from) && (to == null || day <= to) && day.year in years

    /** Something of that month can be chosen. */
    fun month(day: LocalDate): Boolean {
        val first = day.withDayOfMonth(1)
        return first.year in years && (to == null || first <= to) && (from == null || first.plusMonths(1) > from)
    }

    /** The nearest one to [day] that can be chosen. */
    fun nearest(day: LocalDate): LocalDate {
        val least = from ?: LocalDate.of(years.first, 1, 1)
        val most = to ?: LocalDate.of(years.last, 12, 31)
        return if (day < least) least else if (day > most) most else day
    }
}
