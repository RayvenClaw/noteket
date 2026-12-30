package at.linuxio.noteket.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Every
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.logic.DAY
import at.linuxio.noteket.logic.advance
import at.linuxio.noteket.logic.atVet
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.daysLeft
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.lasts
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.name
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.needsForm
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.readNumber
import at.linuxio.noteket.logic.rhythm
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.toLocalTime
import at.linuxio.noteket.logic.usualReminders
import at.linuxio.noteket.phone.Phone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil

/** What can be planned, in the order one is asked. */
private val planKinds = listOf(Kind.VET, Kind.MEDICINE, Kind.CARE, Kind.PARASITE, Kind.VACCINE, Kind.WEIGHT, Kind.FOOD, Kind.NOTE)

fun planLabel(kind: Kind) = when (kind) {
    Kind.VET -> "Vet appointment"
    Kind.WEIGHT -> "Weighing"
    Kind.NOTE -> "Something else"
    Kind.FOOD -> "Feeding"
    else -> kind.label
}

/** It comes at the same days and times as [other]. */
private fun Plan.sameTurns(other: Plan) = due == other.due && dueTime == other.dueTime && every == other.every && unit == other.unit && times == other.times && last == other.last

/** "1 day before". */
fun beforeText(minutes: Int) = when {
    minutes == 0 -> "When it is due"
    minutes % (7 * DAY) == 0 -> "${count(minutes / (7 * DAY), "week")} before"
    minutes % DAY == 0 -> "${count(minutes / DAY, "day")} before"
    minutes % 60 == 0 -> "${count(minutes / 60, "hour")} before"
    else -> "$minutes minutes before"
}

/** How many days a treatment usually takes. */
private val lengths = listOf(5, 7, 10, 14)

/** From the first to the last day, both included. */
private val Plan.length get() = last?.let { due.daysUntil(it) + 1 }

@Composable
fun PlanForm(page: Page.PlanForm) {
    val shell = shell
    val here = spot
    val library = library
    val today = today
    val old = library.plan(page.id)
    // the same when one comes back to it from another page
    val initial by rememberDraft {
        old ?: Plan(
            petId = page.petId.takeIf { it != 0L } ?: library.pets.filter { it.present }.let { here -> if (here.size == 1) here.single().id else 0 },
            kind = page.kind, due = if (page.day.isNotEmpty()) LocalDate.parse(page.day) else if (page.kind == Kind.MEDICINE) today else today.plusDays(1), every = if (page.kind == Kind.MEDICINE) 1 else 0, before = usualReminders(page.kind),
        )
    }
    var plan by rememberDraft { initial }
    var pets by rememberDraft { listOf(initial.petId).filter { it != 0L } }
    var stock by rememberSaveable { mutableStateOf(initial.stock?.let { number(it, 4) }.orEmpty()) }
    var perDose by rememberSaveable { mutableStateOf(initial.perDose?.let { number(it, 4) } ?: "1") }
    var everyText by rememberSaveable { mutableStateOf(initial.every.coerceAtLeast(1).toString()) }
    var custom by rememberSaveable { mutableStateOf(initial.every > 1) }
    val had = remember { if (old == null) emptyList() else library.files(Owner.PLAN, old.id) }
    var files by rememberDraft { had }
    TakeShared { files = files + it }
    val pet = library.pet(pets.firstOrNull())
    val times = plan.times.ifEmpty { listOfNotNull(plan.dueTime) }
    // only medicine has these fields
    val stockWrong = plan.kind == Kind.MEDICINE && (stock.isNotBlank() && readNumber(stock) == null || perDose.isNotBlank() && readNumber(perDose) == null)
    val everyWrong = plan.every > 0 && custom && (everyText.toIntOrNull() ?: 0) !in 1..999
    val needsTitle = plan.kind != Kind.VET && plan.kind != Kind.WEIGHT

    fun setTimes(all: List<LocalTime>) {
        val sorted = all.distinct().sorted()
        plan = plan.copy(times = if (sorted.size > 1) sorted else emptyList(), dueTime = sorted.firstOrNull())
    }

    fun setKind(kind: Kind) {
        // what nobody has touched follows the kind
        plan = plan.copy(
            kind = kind, before = if (plan.before == usualReminders(plan.kind)) usualReminders(kind) else plan.before,
            every = if (plan == initial && kind == Kind.MEDICINE) 1 else plan.every, due = if (plan == initial && kind == Kind.MEDICINE) today else plan.due,
            fromDone = kind == Kind.CARE || kind == Kind.PARASITE,
        )
    }

    val dirty = plan != initial || files != had || pets != listOf(initial.petId).filter { it != 0L } || stock != initial.stock?.let { number(it, 4) }.orEmpty() ||
        perDose != (initial.perDose?.let { number(it, 4) } ?: "1") || custom && everyText != plan.every.toString()

    FormPage(
        if (old == null) "Plan" else "Edit plan", dirty,
        when {
            pets.isEmpty() -> "Choose for whom it is."
            needsTitle && plan.title.isBlank() -> "Say what is to be done."
            everyWrong -> "How often? A number from 1 to 999."
            // one that was put off beyond its last day may stay there
            plan.every > 0 && plan.last.let { it != null && it < plan.due } && (plan.last != initial.last || plan.due != initial.due) -> "The last day is before the first."
            stockWrong -> "What is in the package must be a number."
            else -> null
        },
        onSave = {
            // the next time that is still to come; also if a new one is only once a day, or it would begin with being late
            val clocks = plan.times.ifEmpty { if (old == null && plan.every > 0) listOfNotNull(plan.dueTime) else emptyList() }
            val now = shell.clock()
            val first = if (clocks.isEmpty()) plan.dueTime else if (old != null && old.due == plan.due && old.dueTime in clocks) old.dueTime
            else if (plan.due == now.toLocalDate()) clocks.firstOrNull { it >= now.toLocalTime() } else clocks.first()
            val every = if (plan.every > 0) (if (custom) everyText.toInt() else plan.every) else 0
            val kept = old != null && old.due == plan.due && old.every == every && old.unit == plan.unit
            var saved = plan.copy(
                title = plan.title.trim(), note = plan.note.trim(), every = every, dueTime = first ?: plan.dueTime, anchor = if (kept) old!!.anchor else plan.due,
                stock = if (plan.kind == Kind.MEDICINE) readNumber(stock) else null, perDose = if (plan.kind == Kind.MEDICINE && stock.isNotBlank()) readNumber(perDose) else null,
                times = if (every > 0) plan.times else emptyList(), last = if (every > 0) plan.last else null, done = false,
            )
            // all times of today are over already
            if (clocks.isNotEmpty() && first == null) saved = saved.copy(dueTime = clocks.last()).advance(now).let { if (it.done) saved else it }
            // another word in the notes of something finished does not begin it again; another day does
            if (old != null && old.done && plan.copy(every = every).sameTurns(old)) saved = saved.copy(due = old.due, dueTime = old.dueTime, anchor = old.anchor, done = true)
            shell.repo.save(saved, pets, files)
            shell.leave(here)
            shell.say("Saved")
        },
    ) {
        Ask("What is it?") { Chips { for (kind in planKinds) Chip(planLabel(kind), plan.kind == kind, kindIcon(kind)) { setKind(kind) } } }
        PetsField(pets, many = old == null) { pets = it }
        TitleField(plan.kind, plan.title, pet?.species, rememberSuggestions(plan.kind, pet)) { plan = plan.copy(title = it) }
        if (plan.kind == Kind.MEDICINE || plan.kind == Kind.PARASITE) Field(plan.dose, { plan = plan.copy(dose = it) }, "How much", placeholder = if (plan.kind == Kind.MEDICINE) "Half a tablet, with food" else "One pipette")
        Heading("When")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DayField(if (plan.every > 0 && old == null) "First day" else "Day", plan.due, Modifier.weight(1.2f), from = if (old == null) today else null) { day ->
                // a length that was chosen stays as long as it is
                if (day != null) plan = plan.copy(due = day, last = if (old == null && plan.unit == Every.DAY) plan.length.takeIf { it in lengths }?.let { day.plusDays(it - 1L) } ?: plan.last else plan.last)
            }
            if (plan.every == 0) TimeField("Time", times.firstOrNull(), Modifier.weight(1f), placeholder = "All day") { setTimes(listOfNotNull(it)) }
        }
        Ask("Again") {
            val usual = listOf(null, Every.DAY, Every.WEEK, Every.MONTH, Every.YEAR)
            Chips {
                for (unit in usual) Chip(if (unit == null) "Only once" else "Every ${unit.one}", if (unit == null) plan.every == 0 else plan.every > 0 && !custom && plan.unit == unit) {
                    custom = false
                    plan = if (unit == null) plan.copy(every = 0) else plan.copy(every = 1, unit = unit)
                }
                Chip("Other", plan.every > 0 && custom) { custom = true; if (plan.every == 0) plan = plan.copy(unit = Every.WEEK); plan = plan.copy(every = plan.every.coerceAtLeast(2)); everyText = plan.every.toString() }
            }
            if (plan.every > 0 && custom) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(everyText, { everyText = it.filter(Char::isDigit).take(3) }, "Every", Modifier.weight(0.5f), typed = Typed.NUMBER, error = if (everyWrong) "1 to 999" else null)
                Segments(Every.entries.map { it.many.replaceFirstChar(Char::uppercase) }, plan.unit.ordinal, Modifier.weight(1.5f)) { plan = plan.copy(unit = Every.entries[it]) }
            }
        }
        if (plan.every > 0) {
            Ask("Times of the day") {
                if (times.isEmpty() && plan.kind in setOf(Kind.MEDICINE, Kind.FOOD)) Chips {
                    Chip("Mornings") { setTimes(listOf(LocalTime.of(8, 0))) }
                    Chip("Evenings") { setTimes(listOf(LocalTime.of(20, 0))) }
                    Chip("Twice") { setTimes(listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))) }
                    Chip("Three times") { setTimes(listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(20, 0))) }
                }
                TimesChips(times) { setTimes(it) }
            }
            if (times.size < 2) Toggle("Count from the day it was done", plan.fromDone, hint = "If you are late once, the next time moves as well.") { plan = plan.copy(fromDone = it) }
            // from the next time on it would be wrong: some of the days are over by then
            if (old == null && plan.unit == Every.DAY) Ask("For how long") {
                Chips { for (days in lengths) Chip("$days days", plan.length == days) { plan = plan.copy(last = if (plan.length == days) null else plan.due.plusDays(days - 1L)) } }
            }
            DayField("Last day", plan.last, placeholder = "No end", clearable = true, from = plan.due) { plan = plan.copy(last = it) }
        }
        Heading("Remind me")
        val choices = (if (plan.dueTime != null) listOf(0, 60, 120, DAY, 7 * DAY) else listOf(0, DAY, 3 * DAY, 7 * DAY, 14 * DAY)).plus(plan.before).distinct().sorted()
        Chips { for (minutes in choices) Chip(beforeText(minutes), minutes in plan.before) { plan = plan.copy(before = (if (minutes in plan.before) plan.before - minutes else plan.before + minutes).sorted()) } }
        if (plan.before.isEmpty()) Muted("The phone will say nothing.")
        else {
            if (plan.dueTime == null) Muted("At ${settings.remindAt.text()}. You can change that in the settings.")
            Toggle("Every hour until it is done", plan.nag, hint = "For what must not be forgotten.") { plan = plan.copy(nag = it) }
        }
        if (plan.kind == Kind.MEDICINE) {
            Heading("Package")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(stock, { stock = it }, "Left in the package", Modifier.weight(1f), placeholder = "Unknown", typed = Typed.NUMBER)
                Field(perDose, { perDose = it }, "Taken each time", Modifier.weight(1f), typed = Typed.NUMBER)
            }
            val left = plan.copy(stock = readNumber(stock), perDose = readNumber(perDose)).daysLeft()
            Muted(if (left != null && plan.copy(stock = readNumber(stock), perDose = readNumber(perDose)).lasts()) "Enough until the last day." else if (left != null) "Enough for ${count(left, "day")}. The phone tells you before it runs out." else "In tablets, millilitres or drops. Then the phone can tell you before it runs out.")
        }
        if (plan.kind == Kind.VET || plan.kind == Kind.VACCINE) VetPicker("Where", plan.vetId) { plan = plan.copy(vetId = it) }
        Field(plan.note, { plan = plan.copy(note = it) }, "Notes", lines = 3, placeholder = if (plan.kind == Kind.VET) "Empty stomach, bring a stool sample" else "")
        AttachmentsField(files) { files = it }
    }
}

@Composable
private fun TimesChips(times: List<LocalTime>, onChange: (List<LocalTime>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Chips {
        for (time in times) Chip(time.text(), true, Icons.Close) { onChange(times - time) }
        Chip(if (times.isEmpty()) "A time" else "Another time", icon = Icons.Plus) { adding = true }
    }
    TimeDialog(adding, LocalTime.of(if (times.isEmpty()) 9 else 18, 0), { adding = false }) { adding = false; onChange(times + it) }
}

/** One plan, and when it was done before. */
@Composable
fun PlanPage(id: Long) {
    val shell = shell
    val library = library
    val plan = library.plan(id) ?: return Gone()
    val pet = library.pet(plan.petId)
    val today = today
    var later by rememberSaveable { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var earlier by remember { mutableStateOf(false) }
    Hued(pet?.hue ?: 0) {
        Column(Modifier.fillMaxSize()) {
            // in the order of the planner
            val (sooner, next) = remember(library.plans, id) { library.plans.filter { it.open }.let { all -> all.indexOfFirst { it.id == id }.let { at -> if (at < 0) null to null else all.getOrNull(at - 1)?.id to all.getOrNull(at + 1)?.id } } }
            fun other(id: Long?) = id?.let { { shell.nav.swap(Page.OnePlan(it)) } }
            TopBar(planLabel(plan.kind), { shell.back() }) { Neighbours(other(sooner), other(next)) }
            Column(Modifier.weight(1f).leafs(other(sooner), other(next)).verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconTile(kindIcon(plan.kind), 52.dp)
                    Column(Modifier.weight(1f)) {
                        Text(plan.name, color = look.text, style = Type.title)
                        Text(if (plan.done) "Finished" else if (plan.paused) "Paused" else planWhen(plan), color = if (plan.overdue(now)) look.warn else look.muted, style = Type.label)
                    }
                }
                if (plan.open) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("Done", Modifier.weight(1f), Icons.Check, primary = true) { shell.finish(library, plan) }
                    Button("Later", Modifier.weight(0.7f), Icons.Clock) { later = !later }
                }
                // what is written down in a form has its day there; and of a tablet for every day only one that is still open can have been taken
                if (plan.open && !needsForm(plan.kind) && (plan.due < today || plan.every == 0 || plan.fromDone)) {
                    TextButton("Done on an earlier day") { earlier = true }
                    val yesterday = today.minusDays(1)
                    DayDialog(earlier, yesterday, if (plan.every == 0 || plan.fromDone) null else plan.due, yesterday, { earlier = false }) { day ->
                        earlier = false
                        shell.tick(id, "Done ${day.near(today).let { if (it == "Yesterday") "yesterday" else "on $it" }}", day)
                    }
                }
                AnimatedVisibility(plan.open && later) {
                    Ask("When, then?") {
                        fun move(to: LocalDate) { later = false; shell.act("Moved to ${to.near(today).replaceFirstChar(Char::lowercase)}") { shell.repo.postpone(id, to) } }
                        Chips {
                            for ((words, days) in listOf("Tomorrow" to 1L, "In 3 days" to 3L, "In a week" to 7L)) Chip(words) { move(today.plusDays(days)) }
                            Chip("Another day", icon = Icons.Calendar) { choosing = true }
                            if (plan.every > 0) Chip("Not at all this time") { later = false; shell.act("Left out this time") { shell.repo.skip(id, shell.clock()) } }
                        }
                        DayDialog(choosing, maxOf(plan.due, today), today, null, { choosing = false }) { choosing = false; move(it) }
                    }
                }
                Pictures(library.files(Owner.PLAN, id))
                Card(spacing = 2.dp) {
                    if (pet != null) NavRow(pet.name, leading = { Avatar(pet, 40.dp) }) { shell.go(Page.OnePet(pet.id)) }
                    Fact("How often", plan.rhythm() + if (plan.fromDone && plan.every > 0) ", counted from the day it was done" else "")
                    plan.last?.let { Fact("Last day", it.text()) }
                    if (plan.dose.isNotBlank()) Fact("How much", plan.dose)
                    Fact("Reminder", if (plan.before.isEmpty()) "None" else plan.before.sorted().joinToString { beforeText(it).replaceFirstChar(Char::lowercase) }.replaceFirstChar(Char::uppercase) + if (plan.nag) ", and every hour until it is done" else "")
                    if (plan.stock != null) Fact("Left in the package", parts(number(plan.stock, 2), if (plan.lasts()) "enough until the last day" else plan.daysLeft()?.let { "enough for ${count(it, "day")}" })) {
                        if (!plan.done) TextButton("New package") {
                            shell.question = Question("New package", "How much is in it? What is left of the old one is added.", "Add", field = "Tablets, millilitres or drops", typed = Typed.NUMBER) { text ->
                                val amount = readNumber(text)?.takeIf { it > 0 }
                                if (amount == null) shell.say("That is not an amount.") else shell.act("Package added") { shell.repo.refill(id, amount) }
                            }
                        }
                    }
                    if (plan.note.isNotBlank()) Fact("Notes", plan.note)
                }
                if (plan.open && plan.kind.atVet && pet != null) QuestionsCard(pet)
                library.vet(plan.vetId)?.let { Card(spacing = 2.dp) { VetLines(it) } }
                val before = remember(library.entries, id) { library.entries.filter { it.planId == id } }
                if (before.isNotEmpty()) Card(spacing = 2.dp, title = "Done before") {
                    for (entry in before.take(12)) NavRow(parts(entry.date.text(), entry.time?.text()), entry.note.ifBlank { null }) { shell.go(Page.OneEntry(entry.id)) }
                    if (before.size > 12) Muted("and ${before.size - 12} times more")
                }
            }
            ToolBar(buildList {
                add(Tool(Icons.Edit, "Edit") { shell.go(Page.PlanForm(plan.kind, id)) })
                if (!plan.done) add(Tool(if (plan.paused) Icons.Play else Icons.Pause, if (plan.paused) "Go on" else "Pause") { shell.run { shell.repo.save(plan.copy(paused = !plan.paused), listOf(plan.petId)) } })
                if (!plan.done && (plan.kind == Kind.VET || plan.kind == Kind.VACCINE)) add(Tool(Icons.Calendar, "To calendar") {
                    shell.open("There is no calendar app on this phone.") { calendar(library.headline(plan), plan, library.vet(plan.vetId)?.address.orEmpty()) }
                })
                add(Tool(Icons.Trash, "Delete") {
                    shell.back()
                    shell.act("Deleted") { shell.repo.removePlan(id) }
                })
            })
        }
    }
}

/** Hands something to another app. */
fun Shell.open(otherwise: String, order: Phone.() -> Boolean) {
    app.lock.errand()
    if (app.phone.order()) return
    app.lock.stayed()
    say(otherwise)
}
