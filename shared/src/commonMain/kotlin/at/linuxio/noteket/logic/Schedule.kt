package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Every
import at.linuxio.noteket.data.Plan
import kotlin.math.floor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.datetime.until

val Every.chrono
    get(): DateTimeUnit.DateBased = when (this) {
        Every.DAY -> DateTimeUnit.DAY
        Every.WEEK -> DateTimeUnit.WEEK
        Every.MONTH -> DateTimeUnit.MONTH
        Every.YEAR -> DateTimeUnit.YEAR
    }

/** The first of its days after [day], counted from the first one, so that the 31st stays the 31st. */
fun Plan.dayAfter(day: LocalDate): LocalDate? {
    if (every <= 0) return null
    if (day < anchor) return anchor
    var steps = anchor.until(day, unit.chrono) / every * every
    while (true) {
        val next = anchor.plus(steps, unit.chrono)
        if (next > day) return next
        steps += every
    }
}

/** All times of a day it is due at; null stands for the whole day. */
val Plan.clocks: List<LocalTime?> get() = if (times.isEmpty()) listOf(dueTime) else times.distinct().sorted()

/** When it is due: without a time, the day has until its end. */
val Plan.deadline: LocalDateTime get() = due.atTime(dueTime ?: LocalTime.of(23, 59, 59))

/** Which of its turns is the next one. Whoever answers a reminder answers for that one only. */
val Plan.turn: String get() = "$due ${dueTime ?: ""}".trim()

fun Plan.overdue(now: LocalDateTime) = open && deadline < now

private data class Turn(val day: LocalDate, val time: LocalTime?) {
    fun after(now: LocalDateTime) = day.atTime(time ?: LocalTime.MIDNIGHT) > now
}

private fun Plan.turnAfter(turn: Turn): Turn? {
    val time = turn.time
    val later = if (time == null) null else clocks.firstOrNull { it != null && it > time }
    if (later != null) return Turn(turn.day, later)
    return dayAfter(turn.day)?.let { Turn(it, clocks.first()) }
}

/**
 * The same at the turn after this one, as if nobody had done anything; null if this is the last one, or if the next one
 * depends on when this one is done.
 */
fun Plan.following(): Plan? {
    if (every <= 0) return null
    val turn = turnAfter(Turn(due, dueTime)) ?: return null
    if (fromDone && turn.day != due || last != null && turn.day > last) return null
    return copy(due = turn.day, dueTime = turn.time)
}

/** This turn and all that follow it. */
fun Plan.turns(): Sequence<Plan> = generateSequence(this, Plan::following)

/** At the latest turn that has come already: of a tablet that was not ticked off for days, the one of today. */
fun Plan.current(now: LocalDateTime): Plan = turns().drop(1).takeWhile { !Turn(it.due, it.dueTime).after(now) }.lastOrNull() ?: this

/** At that [turn]; null if it is over, or never was one. */
fun Plan.at(turn: String): Plan? = turns().takeWhile { it.turn <= turn }.lastOrNull()?.takeIf { it.turn == turn }

/**
 * The plan after it was done, or left out, at [now]. Whoever comes back after a week does not have to tick off every day
 * of it: it goes on with the latest turn that has come already, or else with the next one. One that is [skipped] before its
 * day has come counts from that day, or else leaving out the one of tomorrow would lead to tomorrow again.
 */
fun Plan.advance(now: LocalDateTime, skipped: Boolean = false): Plan {
    if (every <= 0) return copy(done = true)
    val today = now.toLocalDate()
    val next: Turn
    val start: LocalDate
    val time = dueTime
    val laterToday = if (time == null) null else clocks.firstOrNull { it != null && it > time }
    if (fromDone && laterToday == null) {
        next = Turn((if (skipped) maxOf(today, due) else today).plus(every.toLong(), unit.chrono), clocks.first())
        start = next.day
    } else {
        var turn = turnAfter(Turn(due, dueTime))!!
        while (!turn.after(now)) {
            val following = turnAfter(turn)!!
            if (following.after(now)) break
            turn = following
        }
        next = turn
        start = anchor
    }
    if (last != null && next.day > last) return copy(done = true)
    return copy(due = next.day, dueTime = next.time, anchor = start)
}

/** The same with what was taken out of the package. */
fun Plan.tick(now: LocalDateTime): Plan {
    val left = stock?.let { have -> (have - (perDose ?: 0.0)).coerceAtLeast(0.0) }
    return advance(now).copy(stock = left)
}

/**
 * The same if it was done on [day], perhaps some days ago, and is only ticked off now. Then the turn of that day is the one
 * that was done, and whatever has come since is still open.
 */
fun Plan.tick(day: LocalDate, now: LocalDateTime): Plan {
    if (day >= now.toLocalDate()) return tick(now)
    val then = day.atTime(LocalTime.of(23, 59, 59))
    val next = tick(then)
    return if (due < day && !next.done && next.due == day) next.advance(then) else next
}

/** What is in the package will do until the last day, so there is no need for another one. */
fun Plan.lasts(): Boolean {
    val end = last ?: return false
    val each = perDose?.takeIf { it > 0 } ?: return false
    var turns = floor((stock ?: return false) / each + 1e-9).toLong()
    var turn: Turn? = Turn(due, dueTime)
    while (turn != null && turn.day <= end) {
        if (turns-- <= 0) return false
        turn = turnAfter(turn)
    }
    return true
}

/** "Enough for 3 more days" if a medicine is used up soon, or else null. */
fun Plan.stockLine(today: LocalDate): String? {
    val left = daysLeft() ?: return null
    if (!open || lasts() || daysBetween(today, due.plusDays(left)) > 5) return null
    return enough(left)
}

/** How long the package will do, if that is [left] more days. Less than a day can still be the tablet for this evening. */
fun Plan.enough(left: Int): String {
    if (left > 0) return "Enough for ${count(left, "more day")}"
    val turns = floor((stock ?: 0.0) / (perDose?.takeIf { it > 0 } ?: 1.0) + 1e-9).toInt()
    return if (turns > 0) "Enough for ${count(turns, "more time")}" else "Not enough for the next time"
}

/** How many days what is left in the package will do. */
fun Plan.daysLeft(): Int? {
    val have = stock ?: return null
    val each = perDose?.takeIf { it > 0 } ?: return null
    if (every <= 0) return null
    val turns = floor(have / each + 1e-9)
    val days = every * when (unit) {
        Every.DAY -> 1.0
        Every.WEEK -> 7.0
        Every.MONTH -> 30.4
        Every.YEAR -> 365.0
    }
    // a century says as much as more of it, and is still a day that exists
    return (turns / clocks.size * days).coerceAtMost(36_500.0).toInt()
}

/** "Every 3 months", "Twice a day", "Every day at 08:00". */
fun Plan.rhythm(): String {
    val times = clocks.filterNotNull().joinToString(", ") { it.text() }
    val how = when {
        every <= 0 -> "Once"
        every == 1 -> "Every ${unit.one}"
        else -> "Every $every ${unit.many}"
    }
    return if (times.isEmpty()) how else "$how at $times"
}

/** The days from [from] to [to] on which it will be due, as it looks today. */
fun Plan.days(from: LocalDate, to: LocalDate): List<LocalDate> {
    if (!open || due > to) return emptyList()
    val all = mutableListOf<LocalDate>()
    // it may have been put off beyond its last day
    if (due >= from) all += due
    var day = dayAfter(due)
    while (day != null && day <= to && (last == null || day <= last)) {
        if (day >= from) all += day
        day = dayAfter(day)
    }
    return all
}
