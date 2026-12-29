package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.VetQuestion
import kotlinx.datetime.LocalDate

// What somebody wants to ask the vet: it waits for the next visit, and with its answer it belongs to that one.

/** For this one goes to the vet, and can ask something. */
val Kind.atVet get() = this == Kind.VET || this == Kind.VACCINE

/** With what the vet said on that [day] at that visit; without an answer it waits again. */
fun VetQuestion.answered(answer: String, day: LocalDate, visit: Long?) =
    if (answer.isBlank()) copy(answer = "", answered = null, entryId = null) else copy(answer = answer, answered = day, entryId = visit)

/** What is still to be asked, in the order it came to mind. */
fun Library.toAsk(petId: Long): List<VetQuestion> = questions.filter { it.petId == petId && it.open }

/** What was answered at a visit. */
fun Library.askedAt(entryId: Long): List<VetQuestion> = questions.filter { it.entryId == entryId }

/** What the form of a [visit] asks for: what it has answered, what is open, and what was answered on that day before the visit was written down. */
fun Library.questionsFor(visit: Entry, pets: List<Long>): List<VetQuestion> = if (!visit.kind.atVet) emptyList() else questions.filter {
    if (it.entryId != null) visit.id != 0L && it.entryId == visit.id
    // a visit of long ago could not answer what came to mind later
    else it.petId in pets && (if (it.open) it.noted <= visit.date else it.answered == visit.date)
}

/** Somebody goes to the vet with this pet today, or should have gone already. */
fun Library.vetToday(petId: Long, today: LocalDate) = plans.any { it.petId == petId && it.open && it.kind.atVet && it.due <= today }

/** How many questions there are for an appointment, in words. */
fun Library.questionsLine(plan: Plan): String? = if (!plan.kind.atVet) null else toAsk(plan.petId).size.takeIf { it > 0 }?.let { "${count(it, "question")} to ask" }
