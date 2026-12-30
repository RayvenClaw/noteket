package at.linuxio.noteket.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.VetQuestion
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.toAsk
import at.linuxio.noteket.logic.toLocalDate

// What one wants to ask the vet, from the moment it comes to mind to the answer.

@Composable
fun QuestionForm(id: Long, petId: Long) {
    val shell = shell
    val here = spot
    val library = library
    val today = today
    val old = library.questions.firstOrNull { it.id == id }
    if (id != 0L && old == null) return Gone()
    val initial by rememberDraft {
        old ?: VetQuestion(petId = petId.takeIf { it != 0L } ?: library.pets.filter { it.present }.let { here -> if (here.size == 1) here.single().id else 0 }, noted = today)
    }
    var question by rememberDraft { initial }
    var pets by rememberDraft { listOf(initial.petId).filter { it != 0L } }
    val had = remember { if (old == null) emptyList() else library.files(Owner.QUESTION, old.id) }
    var files by rememberDraft { had }
    TakeShared { files = files + it }
    FormPage(
        if (old == null) "Question for the vet" else "Edit question", question != initial || files != had || pets != listOf(initial.petId).filter { it != 0L },
        if (pets.isEmpty()) "Choose for whom it is." else if (question.text.isBlank()) "Write the question first." else null,
        actions = {
            if (old != null) IconButton(Icons.Trash, "Delete the question") {
                shell.leave(here)
                shell.act("Deleted") { shell.repo.removeQuestion(id) }
            }
        },
        onSave = {
            shell.repo.save(question.copy(text = question.text.trim()), pets, shell.clock().toLocalDate(), files)
            shell.leave(here)
            shell.say(if (old == null) "Saved for the next visit" else "Saved")
        },
    ) {
        // an answer from a visit belongs to the pet that was there
        if (old?.entryId == null) PetsField(pets, many = old == null) { pets = it }
        Field(question.text, { question = question.copy(text = it) }, "What do you want to ask", lines = 3, now = old == null, placeholder = "Is it normal that…")
        if (old == null) Muted("You see it again on the day of the visit, and in the report for the vet.")
        else Field(question.answer, { question = question.copy(answer = it) }, "What the vet said", lines = 3)
        AttachmentsField(files) { files = it }
    }
}

/** One question, and about whom it is if there are several pets. */
@Composable
fun QuestionRow(question: VetQuestion, withPet: Boolean = true) {
    val shell = shell
    val library = library
    val pet = library.pet(question.petId)
    Hued(pet?.hue ?: 0) {
        NavRow(question.text, parts(pet?.name?.takeIf { withPet && library.pets.size > 1 }, question.answer.lineSequence().first()), leading = { Cover(Owner.QUESTION, question.id) { IconTile(Icons.Ask) } }) { shell.go(Page.QuestionForm(question.id)) }
    }
}

/** What there is to ask about a pet, and with [answers] the way to what was answered before. */
@Composable
fun QuestionsCard(pet: Pet, answers: Boolean = false) {
    val shell = shell
    val library = library
    val open = library.toAsk(pet.id)
    Card(spacing = 2.dp, title = "Questions for the vet", action = if (pet.present) "Add" else null, onAction = { shell.go(Page.QuestionForm(petId = pet.id)) }) {
        if (open.isEmpty()) Muted("Jot them down as they come to mind. You see them again on the day of the visit.")
        for (question in open) QuestionRow(question, withPet = false)
        val told = if (answers) library.questions.count { it.petId == pet.id && !it.open } else 0
        if (told > 0) TextButton(count(told, "answer") + " so far") { shell.go(Page.Answers(pet.id)) }
    }
}

/** All that the vet has answered about a pet, by visit, the newest first. */
@Composable
fun AnswersPage(petId: Long) {
    val shell = shell
    val library = library
    val pet = library.pet(petId) ?: return Gone()
    val visits = remember(library.questions, petId) { library.questions.filter { it.petId == petId && !it.open }.sortedByDescending { it.answered }.groupBy { it.entryId to it.answered }.values.toList() }
    Hued(pet.hue) {
        SubPage("Answers") {
            if (visits.isEmpty()) Empty(Icons.Ask, "No answers yet", "What the vet says to your questions is kept here.")
            for (some in visits) {
                val visit = library.entry(some.first().entryId)
                Card(spacing = 2.dp, title = parts(some.first().answered?.text(), visit?.heading()), action = if (visit != null) "The visit" else null, onAction = { if (visit != null) shell.go(Page.OneEntry(visit.id)) }) {
                    for (question in some) Fact(question.text, question.answer, { shell.go(Page.QuestionForm(question.id)) })
                }
            }
        }
    }
}
