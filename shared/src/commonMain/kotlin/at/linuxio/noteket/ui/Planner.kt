package at.linuxio.noteket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.days
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.minusMonths
import at.linuxio.noteket.logic.month
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.plusMonths
import at.linuxio.noteket.logic.short
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.withDayOfMonth
import at.linuxio.noteket.phone.firstDayOfWeek
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/** What is to be done, as a list or in a calendar. */
@Composable
fun PlannerPage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    var view by rememberSaveable { mutableStateOf(0) }
    var petAsked by rememberSaveable { mutableStateOf(0L) }
    val here = library.pets.filter { it.present }
    val ids = here.map { it.id }.toSet()
    // its chip is gone when the pet is
    val pet = if (petAsked in ids) petAsked else 0L
    val today = today
    var chosen by rememberDraft { today.toString() }
    // in the calendar for the day one looks at
    val day = if (view == 1 && LocalDate.parse(chosen) >= today) chosen else ""
    MainBar("Planner") { shell.go(Page.PlanForm(Kind.VET, petId = pet, day = day)) }
    val plans = library.plans.filter { it.petId in ids && (pet == 0L || it.petId == pet) }
    if (library.pets.isEmpty() || library.plans.isEmpty() && view == 0) {
        Empty(
            Icons.Calendar, "Nothing planned", "Vet appointments, tablets twice a day, nails every six weeks, the next booster: the phone reminds you, even without a connection.",
            if (library.pets.isEmpty()) "Add your first pet" else "Plan something", Modifier.weight(1f),
        ) { shell.go(if (library.pets.isEmpty()) Page.PetForm() else Page.PlanForm(Kind.VET)) }
        return@Column
    }
    Tabs(listOf("List", "Calendar"), view) { view = it }
    if (here.size > 1) Box(Modifier.padding(top = 10.dp)) { PetChips(pet, here) { petAsked = it } }
    Column(Modifier.weight(1f).turns(rememberTurn(view, view))) {
        if (view == 0) PlanList(plans, Modifier.weight(1f)) else Calendar(library, plans, pet, chosen, { chosen = it }, Modifier.weight(1f))
    }
}

@Composable
private fun PlanList(plans: List<Plan>, modifier: Modifier) {
    val now = now
    val today = today
    val list = rememberLazyListState()
    OnAgain { list.animateScrollToItem(0) }
    var past by rememberSaveable { mutableStateOf(false) }
    val open = plans.filter { it.open }
    val groups = listOf(
        "Overdue" to open.filter { it.overdue(now) },
        "Today" to open.filter { !it.overdue(now) && it.due <= today },
        "Next seven days" to open.filter { it.due > today && it.due <= today.plusDays(7) },
        "Later" to open.filter { it.due > today.plusDays(7) },
        "Paused" to plans.filter { it.paused && !it.done },
    )
    val done = plans.filter { it.done }.sortedByDescending { it.due }
    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(bottom = 16.dp)) {
        for ((name, some) in groups) if (some.isNotEmpty()) {
            item(name) { Section(name, color = if (name == "Overdue") look.warn else look.muted) }
            items(some, { it.id }) { PlanRow(it, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) }
        }
        if (open.isEmpty()) item { Box(Modifier.padding(16.dp)) { Muted("Nothing is open.") } }
        if (done.isNotEmpty()) {
            item("past") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Chip(count(done.size, "finished one", "finished ones"), past, more = true) { past = !past }
                }
            }
            if (past) items(done, { it.id }) { PlanRow(it, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) }
        }
    }
}

@Composable
private fun Calendar(library: Library, plans: List<Plan>, pet: Long, day: String, onDay: (String) -> Unit, modifier: Modifier) {
    val shell = shell
    val today = today
    var month by rememberDraft { LocalDate.parse(day).withDayOfMonth(1).toString() }
    val first = LocalDate.parse(month)
    val chosen = LocalDate.parse(day)
    val monday = remember { firstDayOfWeek() }
    val start = first.minusDays(((first.dayOfWeek.isoDayNumber - monday + 7) % 7).toLong())
    val weeks = if (start.plusDays(35) >= first.plusMonths(1)) 5 else 6
    val end = start.plusDays(weeks * 7L - 1)
    val due = remember(plans, start) { plans.flatMap { plan -> plan.days(start, end).map { it to plan } }.groupBy({ it.first }, { it.second }) }
    val entries = remember(library.entries, pet, start) { library.entries.filter { it.date in start..end && (pet == 0L || it.petId == pet) }.groupBy { it.date } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(first.month(), Modifier.weight(1f).padding(start = 8.dp), look.text, style = Type.heading)
                    if (first != today.withDayOfMonth(1)) TextButton("Today") { month = today.withDayOfMonth(1).toString(); onDay(today.toString()) }
                    IconButton(Icons.Back, "Previous month", tint = look.muted) { month = first.minusMonths(1).toString() }
                    IconButton(Icons.Next, "Next month", tint = look.muted) { month = first.plusMonths(1).toString() }
                }
                Row {
                    for (i in 0..6) Text(
                        DayOfWeek.entries[(monday - 1 + i) % 7].short, Modifier.weight(1f), look.muted, style = Type.tag,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                for (week in 0 until weeks) Row {
                    for (i in 0 until 7) {
                        val at = start.plusDays(week * 7L + i)
                        DayCell(at, at == chosen, at == today, at.month == first.month, due[at].orEmpty().isNotEmpty(), entries[at].orEmpty().isNotEmpty(), Modifier.weight(1f)) { onDay(at.toString()) }
                    }
                }
            }
        }
        item { Section(chosen.near(today)) }
        val open = due[chosen].orEmpty()
        items(open, { "plan ${it.id}" }) { plan ->
            if (plan.due == chosen) PlanRow(plan, Modifier.padding(horizontal = 16.dp, vertical = 5.dp))
            else PlanRow(plan.copy(due = chosen, done = true), Modifier.padding(horizontal = 16.dp, vertical = 5.dp))
        }
        val had = entries[chosen].orEmpty()
        items(had, { it.id }) { entry -> EntryRow(entry, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { shell.go(Page.OneEntry(entry.id)) } }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
                if (open.isEmpty() && had.isEmpty()) Muted("Nothing on this day.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chosen >= today) Button("Plan", Modifier.weight(1f), Icons.Calendar) { shell.go(Page.PlanForm(Kind.VET, petId = pet, day = day)) }
                    if (chosen <= today) Button("Add an entry", Modifier.weight(1f), Icons.Plus) { shell.addingDay = day; shell.adding = pet }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, chosen: Boolean, today: Boolean, inside: Boolean, due: Boolean, had: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.height(50.dp).tap(CircleShape, onTap = onClick).semantics {
        contentDescription = day.text() + (if (due) ", something to do" else "") + if (had) ", with entries" else ""
        selected = chosen
    },
    Arrangement.Center, Alignment.CenterHorizontally,
) {
    Box(
        Modifier.size(32.dp).then(if (chosen) Modifier.background(look.accent, CircleShape) else if (today) Modifier.border(1.5.dp, look.accent, CircleShape) else Modifier), Alignment.Center,
    ) {
        Text("${day.day}", color = if (chosen) look.onAccent else if (inside) look.text else look.muted.copy(alpha = 0.5f), style = Type.tab.copy(fontWeight = if (today || chosen) FontWeight.SemiBold else FontWeight.Normal))
    }
    Row(Modifier.padding(top = 3.dp).height(5.dp), Arrangement.spacedBy(3.dp)) {
        if (due) Box(Modifier.size(5.dp).background(look.accent, CircleShape))
        if (had) Box(Modifier.size(5.dp).background(look.borderControl, CircleShape))
    }
}
