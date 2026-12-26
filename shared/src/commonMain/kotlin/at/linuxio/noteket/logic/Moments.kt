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
)

/** What a plan is about in a few words: "Mimi: Heartworm tablet". */
fun Library.headline(plan: Plan): String = listOfNotNull(pet(plan.petId)?.name, plan.name).joinToString(": ")

val Plan.name get() = title.ifBlank { if (kind == Kind.VET) "Vet appointment" else kind.label }

/** When a plan that is due now or soon is told about. */
fun Plan.moments(remindAt: LocalTime): List<LocalDateTime> {
    if (!open || before.isEmpty()) return emptyList()
    val base = due.atTime(dueTime ?: remindAt)
    val all = before.map { base.minusMinutes(it.toLong()) }.toMutableSet()
    if (nag) for (hour in 1L..6L) base.plusHours(hour).takeIf { it.toLocalDate() == due }?.let(all::add)
    // nobody has ticked it off: once more on each of the next days
    for (day in 1L..3L) all += due.plusDays(day).atTime(remindAt)
    return all.sorted()
}

fun Library.text(plan: Plan, at: LocalDateTime): String {
    val today = at.toLocalDate()
    val time = plan.dueTime?.let { plan.due.atTime(it).near(today) } ?: plan.due.near(today)
    return parts(if (plan.due < today) "Still open: $time" else time, plan.dose, vet(plan.vetId)?.name)
}

/** All that is to be told after [after]: finitely many, because each plan is asked only about the time it is due next. */
fun Library.moments(remindAt: LocalTime, birthdays: Boolean, after: LocalDateTime): List<Moment> {
    val here = pets.filter { it.present }.associateBy { it.id }
    val all = mutableListOf<Moment>()
    for (plan in plans) {
        if (plan.petId !in here) continue
        for (at in plan.moments(remindAt)) if (at > after) {
            all += Moment(at, "plan-${plan.id}", headline(plan), text(plan, at), plan.petId, plan.id)
        }
        val left = plan.daysLeft()
        if (plan.open && left != null && !plan.lasts()) {
            val low = plan.due.plusDays((left - 5L).coerceAtLeast(0)).atTime(remindAt)
            val text = "Enough for ${count(left.coerceAtMost(5), "more day")}"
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
