package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Plan
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** A moment at which the phone says something. */
data class Moment(
    val at: LocalDateTime,
    /** Notifications with the same tag take each other's place. */
    val tag: String,
    val title: String,
    val text: String,
    val petId: Long? = null,
    val planId: Long? = null,
    /** Which turn of the plan it is about, see [Plan.turn]. */
    val turn: String? = null,
    /** About a turn after the one that is open: it is told only if nobody ticks that off until then. */
    val ahead: Boolean = false,
)

/** So many turns of a plan are looked at beyond the one that is open. An iPhone gets no more until the app runs again. */
private const val AHEAD = 8

/** What a plan is about in a few words: "Mimi: Heartworm tablet". */
fun Library.headline(plan: Plan): String = listOfNotNull(pet(plan.petId)?.name, plan.name).joinToString(": ")

val Plan.name get() = title.ifBlank { if (kind == Kind.VET) "Vet appointment" else kind.label }

/** When this turn of a plan is told about. */
fun Plan.moments(remindAt: LocalTime): List<LocalDateTime> {
    if (!open || before.isEmpty()) return emptyList()
    val base = due.atTime(dueTime ?: remindAt)
    val all = before.map { base.minusMinutes(it.toLong()) }.toMutableSet()
    if (nag) for (hour in 1L..6L) base.plusHours(hour).takeIf { it.toLocalDate() == due }?.let(all::add)
    // nobody has ticked it off: once more on each of the next days, until its next turn speaks for itself
    val next = following()?.due
    for (day in 1L..3L) due.plusDays(day).let { if (next == null || it < next) all += it.atTime(remindAt) }
    return all.sorted()
}

private fun Plan.near(today: LocalDate) = dueTime?.let { due.atTime(it).near(today) } ?: due.near(today)

/** What is said about a [plan] at that time. If it is about a later turn than the one that is [open], that is said too. */
fun Library.text(plan: Plan, at: LocalDateTime, open: Plan = plan): String {
    val today = at.toLocalDate()
    val time = plan.near(today)
    val since = if (open.turn == plan.turn) null else open.near(today).let { if (open.due < today.minusDays(1)) it else it.replaceFirstChar(Char::lowercase) }
    return parts(if (plan.due < today) "Still open: $time" else time, plan.dose, vet(plan.vetId)?.name, questionsLine(plan), since?.let { "open since $it" })
}

/** The turn that a [moment] is about if it is told only at [now]: another one may have come since. */
fun Plan.told(moment: Moment, now: LocalDateTime): Plan {
    val current = current(now)
    return moment.turn?.takeIf { it > current.turn }?.let(::at) ?: current
}

/**
 * All that is to be told after [after]. What comes again and again is told each time, also if nobody has ticked off the
 * last one: whoever forgets that in the morning still needs the tablet in the evening. Finitely many, see [AHEAD].
 */
fun Library.moments(remindAt: LocalTime, birthdays: Boolean, after: LocalDateTime): List<Moment> {
    val here = pets.filter { it.present }.associateBy { it.id }
    val all = mutableListOf<Moment>()
    for (plan in plans) {
        if (plan.petId !in here) continue
        if (plan.open && plan.before.isNotEmpty()) {
            var ahead = 0
            for (turn in plan.turns()) {
                // long over, and all that was to be said about it
                if (turn.due.plusDays(4) < after.toLocalDate()) continue
                val coming = turn.moments(remindAt).filter { it > after }
                coming.mapTo(all) { Moment(it, "plan-${plan.id}", headline(plan), text(turn, it, plan), plan.petId, plan.id, turn.turn, turn !== plan) }
                if (coming.isNotEmpty() && turn !== plan && ++ahead == AHEAD) break
            }
        }
        val left = plan.daysLeft()
        if (plan.open && left != null && !plan.lasts()) {
            val low = plan.due.plusDays((left - 5L).coerceAtLeast(0)).atTime(remindAt)
            val text = plan.enough(left.coerceAtMost(5))
            if (low > after) all += Moment(low, "stock-${plan.id}", "${headline(plan)} is running low", text, plan.petId, plan.id)
        }
    }
    val today = after.toLocalDate()
    for (food in foods) {
        val out = food.warn?.let { runsOut(food, today) } ?: continue
        val at = out.minusDays(food.warn.toLong()).atTime(remindAt)
        if (at > after) all += Moment(at, "food-${food.id}", "${food.name} is running low", "Runs out ${out.near(at.toLocalDate()).replaceFirstChar(Char::lowercase)}")
    }
    if (birthdays) for (pet in here.values) {
        val birthday = pet.birthday ?: continue
        var next: LocalDate = nextAnniversary(birthday, today)
        if (next.atTime(remindAt) <= after) next = nextAnniversary(birthday, next.plusDays(1))
        all += Moment(next.atTime(remindAt), "birthday-${pet.id}", "${pet.name} turns ${next.year - birthday.year}", "Happy birthday!", pet.id)
    }
    return all.sortedBy { it.at }
}

/** These are done by saying what happened, so a tap on "Done" opens the form. */
fun needsForm(kind: Kind) = kind == Kind.VET || kind == Kind.VACCINE || kind == Kind.WEIGHT || kind == Kind.MEASURE

/** It is time to speak of it. One that was ticked off and comes again tomorrow is not. */
fun Plan.isUp(remindAt: LocalTime, now: LocalDateTime) = open && due.atTime(dueTime ?: remindAt).minusMinutes((before.maxOrNull() ?: 0).toLong()) <= now
