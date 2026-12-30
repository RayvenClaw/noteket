package at.linuxio.noteket.data

import at.linuxio.noteket.logic.advance
import at.linuxio.noteket.logic.answered
import at.linuxio.noteket.logic.askedAt
import at.linuxio.noteket.logic.at
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.minute
import at.linuxio.noteket.logic.name
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.logic.tick
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.toLocalTime
import at.linuxio.noteket.logic.turn
import at.linuxio.noteket.logic.usualReminders
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.millis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** Puts things back as they were before. */
typealias Undo = suspend () -> Unit

/** When something that was entered is to be done again. */
data class Again(val due: LocalDate, val time: LocalTime? = null, val every: Int = 0, val unit: Every = Every.MONTH)

/**
 * All that is written goes through here, so that only the tables it went to are read again, and of the entries only those that
 * were written: somebody who ticks off a tablet does not wait for ten years of them. Used by one at a time.
 */
private class Desk(private val tables: Tables) {
    /** Where something was written since the last state was read. It stays if that was taken back or could not be read. */
    private val changed = mutableSetOf<Table>()

    /** Which entries those were; null if it could be any. */
    private var entries: MutableSet<Long>? = mutableSetOf()

    /** What was written has been read. */
    fun known() {
        changed.clear()
        entries = mutableSetOf()
    }

    /** Everything as it is now. [old] is the last state that was read, if there is one. */
    suspend fun library(old: Library?): Library = when {
        old == null -> tables.library()
        changed.isEmpty() -> old
        else -> tables.library(old, changed, entries)
    }

    suspend fun put(pet: Pet): Long { changed += Table.PETS; return tables.put(pet) }
    suspend fun put(entry: Entry): Long {
        changed += Table.ENTRIES
        // Room answers -1 if the row was there already
        return tables.put(entry).also { entries?.add(if (it == -1L) entry.id else it) }
    }
    suspend fun put(plan: Plan): Long { changed += Table.PLANS; return tables.put(plan) }
    suspend fun put(food: Food): Long { changed += Table.FOODS; return tables.put(food) }
    suspend fun put(diet: Diet): Long { changed += Table.DIETS; return tables.put(diet) }
    suspend fun put(vet: Vet): Long { changed += Table.VETS; return tables.put(vet) }
    suspend fun put(question: VetQuestion): Long { changed += Table.QUESTIONS; return tables.put(question) }
    suspend fun putPets(all: List<Pet>) { changed += Table.PETS; tables.putPets(all) }
    suspend fun putAttachments(all: List<Attachment>) { if (all.isNotEmpty()) changed += Table.ATTACHMENTS; tables.putAttachments(all) }
    suspend fun removeDiets(all: List<Diet>) { changed += Table.DIETS; tables.removeDiets(all) }
    suspend fun removeAttachments(all: List<Attachment>) { if (all.isNotEmpty()) changed += Table.ATTACHMENTS; tables.removeAttachments(all) }
    suspend fun put(some: Library) { note(some); tables.put(some) }
    suspend fun remove(some: Library) { note(some); tables.remove(some) }
    suspend fun replace(all: Library) { changed += Table.entries; entries = null; tables.replace(all) }

    private fun note(some: Library) {
        if (some.pets.isNotEmpty()) changed += Table.PETS
        if (some.entries.isNotEmpty()) changed += Table.ENTRIES
        some.entries.forEach { entries?.add(it.id) }
        if (some.plans.isNotEmpty()) changed += Table.PLANS
        if (some.foods.isNotEmpty()) changed += Table.FOODS
        if (some.diets.isNotEmpty()) changed += Table.DIETS
        if (some.vets.isNotEmpty()) changed += Table.VETS
        if (some.attachments.isNotEmpty()) changed += Table.ATTACHMENTS
        if (some.questions.isNotEmpty()) changed += Table.QUESTIONS
    }
}

/**
 * The one way to read and change things. All of it is kept in memory: a life with several pets is a few thousand
 * entries, and so every page, the search, the reminders and the backup look at the same, whole picture.
 */
class Repo(private val db: Db, private val files: Files, private val store: Store, val trash: Trash) {
    private val tables = Desk(db.tables())
    private val _library = MutableStateFlow<Library?>(null)
    /** null until it has been read. */
    val library: StateFlow<Library?> = _library.asStateFlow()

    /** Is told about every new state, e.g. to set the next alarm. */
    var onChange: suspend (Library) -> Unit = {}

    private val lock = Mutex()

    suspend fun load(): Library = _library.value ?: lock.withLock { _library.value ?: refresh() }

    private suspend fun refresh(): Library {
        val old = _library.value
        val new = withContext(diskThreads) { tables.library(old).like(old).ready() }
        tables.known()
        _library.value = new
        // alarms and the widget: nothing the screen should wait for
        withContext(Dispatchers.Default) { onChange(new) }
        return new
    }

    suspend fun now(): Library = library.filterNotNull().first()

    /** All of it or nothing, also if the phone ends the app in the middle; and whoever asked for it may be gone by then. */
    private suspend fun <T> change(work: suspend (Library) -> T): T = withContext(NonCancellable) { lock.withLock {
        val before = _library.value ?: withContext(diskThreads) { tables.library(null) }
        val result = db.whole { work(before) }
        store.memory { it.copy(changed = maxOf(millis(), it.changed + 1)) }
        refresh()
        result
    } }

    /** Room answers -1 if the row was there already. */
    private fun rowId(answer: Long, old: Long) = if (answer == -1L) old else answer

    /** Deletes, but keeps it in the trash for some weeks. */
    private suspend fun discard(title: String, gone: Library): Undo {
        val kept = withContext(diskThreads) { trash.keep(title, gone) }
        tables.remove(gone)
        return { bringBack(kept) }
    }

    /** Out of the trash again. What belongs to a pet needs that pet. */
    suspend fun bringBack(gone: Gone) {
        val all = load()
        val pets = (all.pets + gone.what.pets).map { it.id }.toSet()
        val needs = gone.what.run { entries.map { it.petId } + plans.map { it.petId } + diets.map { it.petId } + attachments.filter { it.owner == Owner.PET }.map { it.ownerId } + questions.map { it.petId } }
        // a food goes on without a pet that is not there any more
        if (gone.what.foods.isEmpty() && needs.any { it !in pets }) throw IOException("The pet it belongs to is deleted as well. Bring that back first.")
        change { tables.put(gone.what.copy(diets = gone.what.diets.filter { it.petId in pets })) }
        trash.drop(gone.id)
    }

    private fun undo(added: Library = Library(), old: Library = Library()): Undo = { change { tables.remove(added); tables.put(old) } }

    /** From now on something has these pictures and no others; null leaves them as they are. */
    private suspend fun pictures(all: Library, owner: Owner, id: Long, now: List<Attachment>?) {
        if (now == null) return
        val had = all.files(owner, id)
        val keep = now.map { it.file }.toSet()
        tables.removeAttachments(had.filter { it.file !in keep })
        val there = had.map { it.file }.toSet()
        tables.putAttachments(now.filter { it.file !in there }.map { it.copy(id = 0, owner = owner, ownerId = id) })
    }

    // ---- pets ----

    suspend fun save(pet: Pet): Long = change { all ->
        val new = if (pet.id == 0L) pet.copy(position = (all.pets.maxOfOrNull { it.position } ?: 0) + 1) else pet
        rowId(tables.put(new), pet.id)
    }

    suspend fun order(pets: List<Pet>) = change { tables.putPets(pets.mapIndexed { i, pet -> pet.copy(position = i + 1) }) }

    /** With all that is about it. */
    suspend fun removePet(petId: Long): Undo = change { all ->
        val entries = all.entries.filter { it.petId == petId }
        val plans = all.plans.filter { it.petId == petId }
        val questions = all.questions.filter { it.petId == petId }
        val gone = Library(
            pets = all.pets.filter { it.id == petId },
            entries = entries,
            plans = plans,
            diets = all.diets.filter { it.petId == petId },
            attachments = all.files(Owner.PET, petId) + entries.flatMap { all.files(Owner.ENTRY, it.id) } + plans.flatMap { all.files(Owner.PLAN, it.id) } + questions.flatMap { all.files(Owner.QUESTION, it.id) },
            questions = questions,
        )
        discard(all.pet(petId)?.name.orEmpty(), gone)
    }

    // ---- entries ----

    /**
     * Saves an entry with its pictures, for one pet or the same for several. If it was ticked off from a plan, the plan
     * goes on; [again] makes or moves the plan for the next time. [answers] are what the vet said to the questions with these
     * numbers; those without an answer wait for the next visit.
     */
    suspend fun save(entry: Entry, pets: List<Long>, attachments: List<Attachment>, again: Again? = null, now: LocalDateTime = LocalDateTime.now(), answers: Map<Long, String> = emptyMap()): Long =
        change { all ->
            var first = 0L
            for ((i, petId) in pets.distinct().withIndex()) {
                // only the first one is the entry that was opened; the others are new
                val old = if (i == 0) all.entry(entry.id) else null
                val of = if (entry.planId == null) null else all.plan(entry.planId)?.takeIf { it.petId == petId }
                val planId = if (old == null) follow(all, entry.copy(petId = petId), of, again, now) else entry.planId
                val saved = entry.copy(id = old?.id ?: 0, petId = petId, planId = planId)
                val id = rowId(tables.put(saved), saved.id)
                if (i == 0) first = id
                pictures(all, Owner.ENTRY, id, attachments)
                for (question in all.questions) {
                    val here = old != null && question.entryId == old.id
                    if (!here && (question.petId != petId || question.id !in answers)) continue
                    val answer = (answers[question.id] ?: question.answer).trim()
                    val new = question.copy(petId = petId).answered(answer, entry.date, id)
                    if (new != question) tables.put(new)
                }
            }
            first
        }

    /** What becomes of the plan when an entry of its kind is made. */
    private suspend fun follow(all: Library, entry: Entry, from: Plan?, again: Again?, now: LocalDateTime): Long? {
        if (again == null) {
            if (from != null) tables.put(from.tick(entry.date, now))
            return from?.id
        }
        // the booster of the same vaccination is one plan, however often it is given
        val plan = from ?: all.plans.firstOrNull {
            it.petId == entry.petId && it.kind == entry.kind && !it.done && plain(it.name) == plain(entry.title.ifBlank { entry.kind.label })
        }
        // what was given long ago and is written down only now does not move what was planned after a later one
        if (from == null && plan != null && entry.kind != Kind.VET && all.entriesOf(entry.petId).any { it.kind == entry.kind && it.date > entry.date && plain(it.title) == plain(entry.title) }) return plan.id
        // a check-up every year goes on every year, only from another day
        val every = if (again.every > 0) again.every else plan?.every ?: 0
        val new = (plan ?: Plan(petId = entry.petId, kind = entry.kind, title = entry.title, dose = entry.dose, vetId = entry.vetId, before = usualReminders(entry.kind)))
            .copy(due = again.due, dueTime = again.time, times = emptyList(), anchor = again.due, every = every, unit = if (again.every > 0 || plan == null) again.unit else plan.unit, fromDone = again.every > 0 || every > 0 && plan?.fromDone == true, done = false, paused = false)
        return rowId(tables.put(new), new.id)
    }

    suspend fun removeEntry(entryId: Long): Undo = change { all ->
        val entry = all.entry(entryId)
        val title = listOfNotNull(all.pet(entry?.petId)?.name, entry?.heading(store.settings.value.imperial)).joinToString(": ")
        val asked = all.askedAt(entryId)
        discard(title, Library(entries = listOfNotNull(entry), attachments = all.files(Owner.ENTRY, entryId) + asked.flatMap { all.files(Owner.QUESTION, it.id) }, questions = asked))
    }

    // ---- questions for the vet ----

    /** One for a pet, or the same for several. */
    suspend fun save(question: VetQuestion, pets: List<Long>, today: LocalDate = LocalDate.now(), attachments: List<Attachment>? = null): Long = change { all ->
        var first = 0L
        for ((i, petId) in pets.distinct().withIndex()) {
            val saved = question.copy(id = if (i == 0) question.id else 0, petId = petId).answered(question.answer.trim(), question.answered ?: today, question.entryId)
            val id = rowId(tables.put(saved), saved.id)
            pictures(all, Owner.QUESTION, id, attachments)
            if (i == 0) first = id
        }
        first
    }

    suspend fun removeQuestion(id: Long): Undo = change { all ->
        val gone = all.questions.filter { it.id == id }
        discard(listOfNotNull(all.pet(gone.firstOrNull()?.petId)?.name, gone.firstOrNull()?.text).joinToString(": "), Library(questions = gone, attachments = all.files(Owner.QUESTION, id)))
    }

    // ---- plans ----

    /** For one pet, or the same for several. Without [attachments] its pictures stay what they are. */
    suspend fun save(plan: Plan, pets: List<Long>, attachments: List<Attachment>? = null): Long = change { all ->
        var first = 0L
        for ((i, petId) in pets.distinct().withIndex()) {
            val saved = plan.copy(id = if (i == 0) plan.id else 0, petId = petId)
            val id = rowId(tables.put(saved), saved.id)
            pictures(all, Owner.PLAN, id, attachments)
            if (i == 0) first = id
        }
        first
    }

    /**
     * Done, today or on a [day] before: it becomes an entry, and the plan goes on. With a [turn] it is that one, and what
     * was still open before it is left out; but only as long as it is not over, so that a second tap on the same reminder
     * does not count for the tablet after it.
     */
    suspend fun tick(planId: Long, now: LocalDateTime = LocalDateTime.now(), day: LocalDate = now.toLocalDate(), turn: String? = null): Undo? = change { all ->
        val old = all.plan(planId)?.takeIf { !it.done } ?: return@change null
        val plan = (if (turn == null) old else old.at(turn)) ?: return@change null
        val entry = Entry(
            petId = plan.petId, kind = plan.kind, date = day, time = if (day == now.toLocalDate()) now.toLocalTime().minute() else plan.dueTime,
            title = plan.title, dose = plan.dose, vetId = plan.vetId, planId = plan.id,
        )
        val id = tables.put(entry)
        tables.put(plan.tick(day, now))
        undo(added = Library(entries = listOf(entry.copy(id = id))), old = Library(plans = listOf(old)))
    }

    /** Another package of a medicine: what was left counts as well. */
    suspend fun refill(planId: Long, amount: Double): Undo? = change { all ->
        val plan = all.plan(planId) ?: return@change null
        tables.put(plan.copy(stock = (plan.stock ?: 0.0) + amount))
        undo(old = Library(plans = listOf(plan)))
    }

    /** Left out this time. */
    suspend fun skip(planId: Long, now: LocalDateTime = LocalDateTime.now()): Undo? = change { all ->
        val plan = all.plan(planId)?.takeIf { !it.done } ?: return@change null
        tables.put(plan.advance(now, skipped = true))
        undo(old = Library(plans = listOf(plan)))
    }

    /** Not today: this one time on another day. What comes after it stays where it is. */
    suspend fun postpone(planId: Long, to: LocalDate): Undo? = change { all ->
        val plan = all.plan(planId)?.takeIf { !it.done } ?: return@change null
        tables.put(plan.copy(due = to))
        undo(old = Library(plans = listOf(plan)))
    }

    suspend fun removePlan(planId: Long): Undo = change { all ->
        discard(all.plan(planId)?.let(all::headline).orEmpty(), Library(plans = all.plans.filter { it.id == planId }, attachments = all.files(Owner.PLAN, planId)))
    }

    // ---- food ----

    /** Saves a food and who gets it: [diets] are all of its diets that run now, those that are missing end. */
    suspend fun save(food: Food, diets: List<Diet>, today: LocalDate = LocalDate.now(), attachments: List<Attachment>? = null): Long = change { all ->
        val id = rowId(tables.put(food), food.id)
        pictures(all, Owner.FOOD, id, attachments)
        val before = all.diets.filter { it.foodId == id && (it.until == null || it.until >= today) }
        for (diet in diets) {
            val old = before.firstOrNull { it.id == diet.id }
            if (old != null && old.since < today && old.perDay != diet.perDay) {
                // another amount from today on; what was eaten until now stays what it was
                tables.put(old.copy(until = today.minusDays(1)))
                tables.put(diet.copy(id = 0, foodId = id, since = today))
            } else {
                tables.put(diet.copy(foodId = id))
            }
        }
        for (old in before.filter { old -> diets.none { it.id == old.id } }) {
            if (old.since >= today) tables.removeDiets(listOf(old)) else tables.put(old.copy(until = today.minusDays(1)))
        }
        id
    }

    suspend fun save(diet: Diet): Long = change { rowId(tables.put(diet), diet.id) }

    suspend fun removeFood(foodId: Long): Undo = change { all ->
        discard(all.food(foodId)?.name.orEmpty(), Library(foods = all.foods.filter { it.id == foodId }, diets = all.diets.filter { it.foodId == foodId }, attachments = all.files(Owner.FOOD, foodId)))
    }

    // ---- contacts and papers ----

    suspend fun save(vet: Vet, attachments: List<Attachment>? = null): Long = change { all -> rowId(tables.put(vet), vet.id).also { pictures(all, Owner.VET, it, attachments) } }

    suspend fun removeVet(vetId: Long): Undo = change { all ->
        discard(all.vet(vetId)?.name.orEmpty(), Library(vets = all.vets.filter { it.id == vetId }, attachments = all.files(Owner.VET, vetId)))
    }

    suspend fun addPapers(petId: Long, papers: List<Attachment>) =
        change { tables.putAttachments(papers.map { it.copy(id = 0, owner = Owner.PET, ownerId = petId) }) }

    suspend fun removeAttachment(id: Long): Undo = change { all ->
        val gone = all.attachments.filter { it.id == id }
        discard(listOfNotNull(all.pet(gone.firstOrNull()?.ownerId)?.name, gone.firstOrNull()?.name?.ifEmpty { "Picture" }).joinToString(": "), Library(attachments = gone))
    }

    // ---- all of it ----

    /** The trash goes with what it came from: its numbers could mean something else in another library. */
    suspend fun replace(all: Library) {
        change { tables.replace(all) }
        withContext(diskThreads) { trash.empty() }
    }

    /** Deletes the files nothing refers to any more. */
    suspend fun clean() = lock.withLock {
        withContext(diskThreads) {
            trash.clean()
            files.clean(tables.library(_library.value).fileNames() + trash.fileNames())
        }
    }
}
