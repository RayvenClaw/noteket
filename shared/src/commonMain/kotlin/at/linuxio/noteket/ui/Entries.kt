package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Again
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Every
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Measure
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Species
import at.linuxio.noteket.logic.FEVER
import at.linuxio.noteket.logic.MANY_BREATHS
import at.linuxio.noteket.logic.WeightUnit
import at.linuxio.noteket.logic.appetites
import at.linuxio.noteket.logic.askedAt
import at.linuxio.noteket.logic.away
import at.linuxio.noteket.logic.chrono
import at.linuxio.noteket.logic.conditions
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.full
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.money
import at.linuxio.noteket.logic.moneyField
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.often
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.logic.plusYears
import at.linuxio.noteket.logic.questionsFor
import at.linuxio.noteket.logic.readMoney
import at.linuxio.noteket.logic.readNumber
import at.linuxio.noteket.logic.severities
import at.linuxio.noteket.logic.short
import at.linuxio.noteket.logic.suggestions
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.toLocalTime
import at.linuxio.noteket.logic.unlikely
import at.linuxio.noteket.logic.weight
import at.linuxio.noteket.logic.weightBefore
import at.linuxio.noteket.logic.weightChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

@Composable
fun EntryForm(page: Page.EntryForm) {
    val shell = shell
    val here = spot
    val library = library
    val settings = settings
    val now = now
    val today = today
    val old = library.entry(page.id)
    val plan = library.plan(page.planId)
    val kind = page.kind
    val before = library.entry(page.like)
    // the same when one comes back to it from another page, a minute later
    val initial by rememberDraft {
        old ?: before?.copy(
            id = 0, date = today, time = now.toLocalTime().takeIf { before.time != null }, planId = null, note = "", until = null, batch = "", diagnosis = "", treatment = "", score = null,
        ) ?: Entry(
            petId = page.petId.takeIf { it != 0L } ?: library.pets.filter { it.present }.let { here -> if (here.size == 1) here.single().id else 0 },
            kind = kind, date = if (page.day.isEmpty()) today else LocalDate.parse(page.day), time = now.toLocalTime().takeIf { page.day.isEmpty() && kind in setOf(Kind.SYMPTOM, Kind.MEDICINE, Kind.MEASURE) },
            title = plan?.title.orEmpty(), dose = plan?.dose.orEmpty(), vetId = plan?.vetId, planId = plan?.id,
            measure = if (kind == Kind.MEASURE) Measure.TEMPERATURE else null,
        )
    }
    val had = remember { if (old == null) emptyList() else library.files(Owner.ENTRY, old.id) }
    var entry by rememberDraft { initial }
    var files by rememberDraft { had }
    var pets by rememberDraft { listOf(initial.petId).filter { it != 0L } }
    val pet = library.pet(pets.firstOrNull())
    // a picture shared from another app belongs to the entry it was shared for
    LaunchedEffect(Unit) {
        if (shell.shared.isNotEmpty()) {
            files = files + shell.shared
            shell.shared = emptyList()
        }
    }
    val previous = pet?.let { library.weightBefore(entry.copy(petId = it.id)) }
    val usual = previous ?: pet?.let { library.weights(it.id).lastOrNull() }
    var unit by rememberSaveable { mutableStateOf(WeightUnit.fitting(initial.value ?: usual?.value ?: if (pet?.species?.small == true) 100.0 else 4000.0, settings.imperial)) }
    val startValue = remember { if (kind == Kind.WEIGHT) weightText(initial.value, unit) else initial.value?.let { number(it, 4) }.orEmpty() }
    var value by rememberSaveable { mutableStateOf(startValue) }
    var alone by rememberSaveable { mutableStateOf("") }
    var arm by rememberSaveable { mutableStateOf(false) }
    val startCost = remember { initial.cost?.let { moneyField(it, settings.currency) }.orEmpty() }
    var cost by rememberSaveable { mutableStateOf(startCost) }
    // "again in": how many, of what; for a vaccination the day it runs out, for a visit the next appointment
    var every by rememberSaveable { mutableStateOf(if (kind == Kind.PARASITE && plan != null) plan.every else 0) }
    var unitOf by rememberSaveable { mutableStateOf(if (kind == Kind.PARASITE && plan != null) plan.unit else Every.WEEK) }
    var remind by rememberSaveable { mutableStateOf(kind == Kind.VACCINE) }
    var next by rememberDraft { "" }
    var nextTime by rememberDraft { "" }

    // what one wanted to ask; an answer that was changed here is kept apart until it is saved
    var answers by rememberDraft { emptyMap<Long, String>() }
    val asked = remember(library.questions, entry.id, entry.date, pets) { library.questionsFor(entry, pets) }

    val grams = if (arm) grams(value, unit)?.let { both -> grams(alone, unit)?.let { both - it } }?.takeIf { it > 0 } else grams(value, unit, initial.value)
    val number = readNumber(value)
    val cents = readMoney(cost, settings.currency)
    val missing = when {
        pets.isEmpty() -> "Choose for whom it is."
        kind == Kind.WEIGHT && grams == null -> if (arm && value.isNotBlank() && alone.isNotBlank()) "With the pet you must weigh more than alone." else "Type the weight first."
        kind == Kind.MEASURE && number == null -> "Type the value first."
        kind == Kind.NOTE && entry.title.isBlank() && entry.note.isBlank() && files.isEmpty() -> "Write something, or add a picture."
        entry.until.let { it != null && it < entry.date } -> if (kind == Kind.VACCINE) "It cannot protect until a day before it was given." else "It cannot be over before it began."
        cost.isNotBlank() && cents == null -> "The cost is not an amount."
        else -> null
    }
    val dirty = entry != initial || files != had || value != startValue || cost != startCost || alone.isNotEmpty() || pets != listOf(initial.petId).filter { it != 0L } || next.isNotEmpty() || asked.any { q -> answers[q.id].let { it != null && it != q.answer } } ||
        old == null && kind == Kind.PARASITE && (every != (plan?.every ?: 0) || every > 0 && unitOf != plan?.unit)

    FormPage(
        if (old == null) kind.add else "Edit ${kind.label.lowercase()}", dirty, missing,
        onSave = {
            suspend fun save() {
                val again = when {
                    old != null -> null
                    kind == Kind.VACCINE && remind && entry.until.let { it != null && it >= today } -> Again(entry.until!!)
                    kind == Kind.PARASITE && every > 0 -> Again(entry.date.plus(every.toLong(), unitOf.chrono), every = every, unit = unitOf)
                    kind == Kind.VET && next.isNotEmpty() -> Again(LocalDate.parse(next), nextTime.ifEmpty { null }?.let(LocalTime::parse))
                    else -> null
                }
                shell.repo.save(
                    entry.copy(title = entry.title.trim(), note = entry.note.trim(), value = when (kind) { Kind.WEIGHT -> grams; Kind.MEASURE -> number; else -> entry.value }, cost = cents?.takeIf { it > 0 }),
                    pets, files, again, shell.clock(), asked.associate { it.id to (answers[it.id] ?: it.answer) },
                )
                shell.leave(here)
                shell.say(if (again != null) "Saved. The phone will remind you." else "Saved")
            }
            // a point in the wrong place would be the reason for a wrong warning, or hide a true one
            val odd = pet != null && kind == Kind.WEIGHT && grams != null && grams != old?.value && previous != null && pet.unlikely(grams, entry.date, previous)
            if (!odd) save()
            else shell.question = Question(
                "Is ${weight(grams, settings.imperial)} right?", "On ${previous.date.text()} ${pet.name} weighed ${weight(previous.value!!, settings.imperial)}. Look at the point and at the unit.", "Save it", "Change it",
            ) { shell.run { save() } }
        },
    ) {
        PetsField(pets, many = old == null && plan == null && kind != Kind.WEIGHT && kind != Kind.MEASURE) { pets = it }
        // of a moment the picture is what counts
        if (kind == Kind.NOTE) AttachmentsField(files) { files = it }
        when (kind) {
            Kind.WEIGHT -> {
                WeightField(if (arm) "You with ${pet?.name ?: "the pet"}" else "Weight", value, unit, now = old == null && pets.isNotEmpty(), placeholder = if (arm) "" else previous?.let { "last ${weightText(it.value, unit)}" }.orEmpty(), onText = { value = it }) { unit = it }
                if (arm) Field(alone, { alone = it }, "You alone (${unit.label})", typed = Typed.NUMBER)
                if (grams != null && (arm || previous != null)) Label(
                    parts(if (arm) weight(grams, settings.imperial) else null, previous?.let { "${weightChange(grams - it.value!!, settings.imperial)} since ${it.date.text()}" }),
                )
                Toggle("Weighed on my arm", arm, hint = "Weigh yourself with the pet and then alone; the app takes one from the other.") { arm = it; if (it && unit == WeightUnit.GRAM) unit = WeightUnit.KILO }
                Ask("Body condition") {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                        for (i in 1..9) Box(
                            Modifier.weight(1f).height(48.dp).tap(Shapes.small, eased(if (entry.score == i) look.accentSoft else look.surface), role = Role.Checkbox) { entry = entry.copy(score = if (entry.score == i) null else i) }
                                .semantics { selected = entry.score == i; contentDescription = "$i of 9, ${conditions[i - 1]}" },
                            Alignment.Center,
                        ) { Text("$i", color = if (entry.score == i) look.accentText else look.text, style = Type.tab.strong()) }
                    }
                    Muted(entry.score?.let { conditions[it - 1] } ?: "1 is emaciated, 4 to 5 is ideal, 9 is obese. Can you feel the ribs without pressing?")
                }
            }
            Kind.MEASURE -> {
                Ask("What did you measure?") { Chips { for (measure in Measure.entries) Chip(measure.label, entry.measure == measure) { entry = entry.copy(measure = measure) } } }
                if (entry.measure == Measure.OTHER) Field(entry.title, { entry = entry.copy(title = it) }, "What", placeholder = "Ketones")
                Field(value, { value = it }, parts(entry.measure?.label?.takeIf { entry.measure != Measure.OTHER } ?: "Value", entry.measure?.unit, by = " in ").replace(" in per", " per"), typed = Typed.NUMBER, error = if (value.isNotBlank() && number == null) "Not a number" else null)
                // above 45 it was not read in °C
                if (entry.measure == Measure.TEMPERATURE && number != null && number > FEVER && number < 45 && pet?.species in setOf(Species.DOG, Species.CAT)) Notice("More than ${number(FEVER, 1)} °C is high for a dog or a cat. Excitement or a warm day can do that too. Measure again when it has rested, and ask your vet if it stays like that.", Icons.Thermometer)
                if (entry.measure == Measure.BREATHS) {
                    BreathCounter { value = number(it, 0) }
                    if (number != null && number > MANY_BREATHS && pet?.species in setOf(Species.DOG, Species.CAT)) Notice("More than $MANY_BREATHS a minute while it rests is a lot for a dog or a cat. Count again later, and ask your vet if it stays like that.", Icons.Pulse)
                }
            }
            else -> TitleField(kind, entry.title, pet?.species, rememberSuggestions(kind, pet)) { entry = entry.copy(title = it) }
        }
        when (kind) {
            Kind.SYMPTOM -> Ask("How bad?") { Segments(severities, (entry.score ?: 0) - 1) { entry = entry.copy(score = if (entry.score == it + 1) null else it + 1) } }
            Kind.FOOD -> Ask("Appetite") { Segments(appetites, (entry.score ?: 0) - 1) { entry = entry.copy(score = if (entry.score == it + 1) null else it + 1) } }
            Kind.MEDICINE -> Field(entry.dose, { entry = entry.copy(dose = it) }, "How much", placeholder = "Half a tablet")
            Kind.PARASITE -> Field(entry.dose, { entry = entry.copy(dose = it) }, "Product and amount")
            else -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DayField(if (kind == Kind.HEAT) "From" else "Day", entry.date, Modifier.weight(1.2f), to = today) { if (it != null) entry = entry.copy(date = it) }
            TimeField("Time", entry.time, Modifier.weight(1f)) { entry = entry.copy(time = it) }
        }
        if (asked.isNotEmpty()) {
            Heading("Your questions")
            for (question in asked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(question.text)
                if (pets.size > 1) library.pet(question.petId)?.let { Muted("about ${it.name}") }
                Field(answers[question.id] ?: question.answer, { answers = answers + (question.id to it) }, "Answer", lines = 2)
            }
            Muted("What has no answer waits for the next visit.")
            Heading("The visit")
        }
        when (kind) {
            Kind.VACCINE -> {
                DayField("Protects until", entry.until, clearable = true, from = entry.date) { entry = entry.copy(until = it) }
                Chips { for (years in 1L..3L) Chip(if (years == 1L) "1 year" else "$years years", entry.until == entry.date.plusYears(years)) { entry = entry.copy(until = entry.date.plusYears(years)) } }
                if (old == null && entry.until.let { it != null && it >= today }) Toggle("Remind me before", remind, hint = "Two weeks before it runs out, and on that day.") { remind = it }
                Field(entry.batch, { entry = entry.copy(batch = it) }, "Batch number", typed = Typed.CODE)
            }
            Kind.PARASITE -> if (old == null) Ask("Again in") {
                val choices = listOf(0 to Every.WEEK, 4 to Every.WEEK, 8 to Every.WEEK, 3 to Every.MONTH, 6 to Every.MONTH)
                Chips {
                    for ((n, u) in (if (plan != null && plan.every > 0) choices + (plan.every to plan.unit) else choices).distinct()) {
                        Chip(if (n == 0) "Do not remind me" else "$n ${if (n == 1) u.one else u.many}", every == n && (n == 0 || unitOf == u)) { every = n; unitOf = u }
                    }
                }
            }
            Kind.SYMPTOM -> DayField("Gone since", entry.until, placeholder = "Not gone yet", clearable = true, from = entry.date, to = today) { entry = entry.copy(until = it) }
            Kind.HEAT -> DayField("Over since", entry.until, clearable = true, from = entry.date, to = today) { entry = entry.copy(until = it) }
            Kind.VET -> {
                Field(entry.diagnosis, { entry = entry.copy(diagnosis = it) }, "What the vet found", lines = 2)
                Field(entry.treatment, { entry = entry.copy(treatment = it) }, "Treatment and advice", lines = 2)
            }
            else -> Unit
        }
        if (kind == Kind.VET || kind == Kind.VACCINE) VetPicker("Vet", entry.vetId) { entry = entry.copy(vetId = it) }
        Field(entry.note, { entry = entry.copy(note = it) }, "Notes", lines = 3)
        if (kind != Kind.NOTE) AttachmentsField(files) { files = it }
        if (kind != Kind.WEIGHT && kind != Kind.MEASURE && kind != Kind.HEAT) Field(cost, { cost = it }, "Cost in ${settings.currency}", typed = Typed.NUMBER, last = true, error = if (cost.isNotBlank() && cents == null) "Not an amount" else null)
        if (kind == Kind.VET && old == null) Ask("Next appointment") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DayField("On", next.ifEmpty { null }?.let(LocalDate::parse), Modifier.weight(1.2f), placeholder = "None", clearable = true, from = today) { next = it?.toString().orEmpty() }
                if (next.isNotEmpty()) TimeField("At", nextTime.ifEmpty { null }?.let(LocalTime::parse), Modifier.weight(1f), clearable = false) { nextTime = it?.toString().orEmpty() }
            }
        }
    }
}

/** What was typed before goes through all entries: once, not with every letter. */
@Composable
fun rememberSuggestions(kind: Kind, pet: Pet?): List<String> {
    val library = library
    val today = today
    return remember(library.entries, library.plans, library.pets, kind, pet?.id, pet?.species, today) { library.suggestions(kind, pet?.species, pet?.id, today) }
}

/** A title with what is usual to tap on. */
@Composable
fun TitleField(kind: Kind, title: String, species: Species?, suggestions: List<String>, onChange: (String) -> Unit) {
    val label = when (kind) {
        Kind.VET -> "What for"
        Kind.SYMPTOM -> "What did you notice"
        Kind.PURCHASE, Kind.CARE, Kind.FOOD -> "What"
        Kind.NOTE -> "Title"
        Kind.VACCINE -> "Against what"
        Kind.PARASITE -> "Against what"
        Kind.MEDICINE -> "Which medicine"
        else -> "Title"
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(title, onChange, label)
        // while something is typed only what it may become; what was chosen can be changed for any other
        val fitting = if (title.isBlank() || title in suggestions) suggestions else plain(title).let { typed -> suggestions.filter { typed in plain(it) } }
        if (fitting.isNotEmpty()) Chips { for (word in fitting) Chip(word, title == word) { onChange(if (title == word) "" else word) } }
    }
}

/** One entry to read, with its pictures. */
@Composable
fun EntryPage(id: Long) {
    val shell = shell
    val library = library
    val settings = settings
    val entry = library.entry(id) ?: return Gone()
    val pet = library.pet(entry.petId)
    val files = library.files(Owner.ENTRY, id)
    Hued(pet?.hue ?: 0) {
        Column(Modifier.fillMaxSize()) {
            val (newer, older) = neighbours(entry)
            fun other(id: Long?) = id?.let { { shell.nav.swap(Page.OneEntry(it)) } }
            TopBar(entry.kind.label, { shell.back() }) { Neighbours(other(newer), other(older)) }
            Column(Modifier.weight(1f).leafs(other(newer), other(older)).verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconTile(kindIcon(entry.kind), 52.dp)
                    Column(Modifier.weight(1f)) {
                        Text(entry.heading(settings.imperial), color = look.text, style = Type.title)
                        Muted(parts(entry.date.text(), entry.time?.text(), entry.date.away(today).takeIf { entry.date != today }))
                    }
                }
                if (files.isNotEmpty()) {
                    val names = files.map { it.file }
                    // one picture large, several side by side
                    if (files.size == 1) Box(Modifier.fillMaxWidth().height(260.dp).tap(Shapes.round, look.surface2) { shell.go(Page.Viewer(names)) }) { Photo(files[0].file, 1280, Modifier.fillMaxSize(), "Picture") }
                    else for (line in files.withIndex().chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((i, file) in line) Box(Modifier.weight(1f).height(170.dp).tap(Shapes.radius, look.surface2) { shell.go(Page.Viewer(names, i)) }) { ThumbContent(file) }
                    }
                }
                Card(spacing = 2.dp) {
                    if (pet != null) NavRow(pet.name, leading = { Avatar(pet, 40.dp) }) { shell.go(Page.OnePet(pet.id)) }
                    if (entry.note.isNotBlank()) Fact("Notes", entry.note)
                    if (entry.kind == Kind.WEIGHT) entry.score?.let { Fact("Body condition", "$it of 9: ${conditions[it - 1]}") }
                    if (entry.kind == Kind.WEIGHT && pet != null) library.weights(pet.id).takeWhile { it.id != id }.lastOrNull()?.let { Fact("Since ${it.date.text()}", weightChange(entry.value!! - it.value!!, settings.imperial)) }
                    if (entry.kind == Kind.SYMPTOM) {
                        entry.score?.let { Fact("How bad", severities[it - 1]) }
                        Fact("Gone since", entry.until?.text() ?: "Not gone yet")
                    }
                    if (entry.kind == Kind.FOOD) entry.score?.let { Fact("Appetite", appetites[it - 1]) }
                    if (entry.dose.isNotBlank()) Fact(if (entry.kind == Kind.PARASITE) "Product and amount" else "How much", entry.dose)
                    if (entry.kind == Kind.VACCINE) entry.until?.let { Fact("Protects until", "${it.text()}  ·  ${it.away(today)}") }
                    if (entry.kind == Kind.HEAT) entry.until?.let { Fact("Over since", it.text()) }
                    if (entry.batch.isNotBlank()) Fact("Batch number", entry.batch)
                    if (entry.diagnosis.isNotBlank()) Fact("What the vet found", entry.diagnosis)
                    if (entry.treatment.isNotBlank()) Fact("Treatment and advice", entry.treatment)
                    entry.cost?.let { Fact("Cost", money(it, settings.currency)) }
                    library.vet(entry.vetId)?.let { vet -> NavRow(vet.name, vet.phone, Icons.Stethoscope) { shell.go(Page.VetForm(vet.id)) } }
                    library.plan(entry.planId)?.takeIf { it.open }?.let { plan -> NavRow("Next time", planWhen(plan), Icons.Calendar) { shell.go(Page.OnePlan(plan.id)) } }
                }
                val asked = library.askedAt(id)
                if (asked.isNotEmpty()) Card(spacing = 2.dp, title = "What you asked") {
                    for (question in asked) Fact(question.text, question.answer, { shell.go(Page.QuestionForm(question.id)) })
                }
                if (entry.kind == Kind.SYMPTOM && pet != null) HowOften(entry, pet.died ?: today)
            }
            val day = today
            ToolBar(buildList {
                add(Tool(Icons.Edit, "Edit") { shell.go(Page.EntryForm(entry.kind, id)) })
                // the same once more: the usual food, the same tablet
                if (entry.kind in setOf(Kind.PURCHASE, Kind.MEDICINE, Kind.CARE, Kind.PARASITE, Kind.FOOD, Kind.SYMPTOM) && pet?.present == true) {
                    add(Tool(Icons.Repeat, "Again", "Enter it again for today") { shell.go(Page.EntryForm(entry.kind, petId = entry.petId, like = entry.id)) })
                }
                if (entry.kind == Kind.SYMPTOM && entry.until == null && pet?.present == true) add(Tool(Icons.Check, "It is gone") {
                    shell.run { shell.repo.save(entry.copy(until = maxOf(day, entry.date)), listOf(entry.petId), files) }
                })
                add(Tool(Icons.Trash, "Delete") {
                    shell.back()
                    shell.act("Deleted") { shell.repo.removeEntry(id) }
                })
            })
        }
    }
}

/** The entries before and after this one in the list it was opened from. */
@Composable
private fun neighbours(entry: Entry): Pair<Long?, Long?> {
    val shell = shell
    val library = library
    val below = shell.nav.below?.page
    val found by produceState<Pair<Long?, Long?>>(null to null, library, entry.id) {
        val list = when (below) {
            is Page.OnePet -> library.entriesOf(below.id)
            Page.Diary -> shell.listed?.hits?.entries ?: library.entries
            else -> library.entries
        }
        value = withContext(Dispatchers.Default) {
            val at = list.indexOfFirst { it.id == entry.id }
            // a list that was found earlier may name what is gone by now
            fun there(i: Int) = list.getOrNull(i)?.id?.takeIf { at >= 0 && library.entry(it) != null }
            there(at - 1) to there(at + 1)
        }
    }
    return found
}

/** What a finger does that pushes an opened item aside, as two buttons. */
@Composable
fun Neighbours(previous: (() -> Unit)?, next: (() -> Unit)?) {
    if (previous == null && next == null) return
    IconButton(Icons.Up, "Previous one", enabled = previous != null) { previous?.invoke() }
    IconButton(Icons.Down, "Next one", enabled = next != null) { next?.invoke() }
}

/** How often the same was noticed in the year up to [end]: more often or less is what a vet asks first. */
@Composable
private fun HowOften(entry: Entry, end: LocalDate) {
    val library = library
    val months = remember(library.entries, entry, end) { library.often(entry, end) }
    val sum = months.sumOf { it.second }
    if (sum < 2) return
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    Card(title = "How often") {
        Muted(picked?.let { months[it] }?.let { (month, n) -> "${count(n, "time")} in ${month.month.full} ${month.year}" } ?: "$sum times in twelve months, tap a month to see it alone")
        // there is no half of it, so the axis does not name one
        BarChart(months.map { (month, n) -> month.month.short to n.toDouble() }, { if (it % 1.0 == 0.0) "${it.toInt()}" else "" }, height = 140.dp, picked = picked) { picked = it }
    }
}
