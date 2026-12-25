package at.linuxio.noteket.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.logic.Hits
import at.linuxio.noteket.logic.SearchIndex
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.month
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.stockLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [asked] is what it answers: another question is seen from its top. */
private class Listed(val hits: Hits, val asked: String)

/** All that has happened, newest first; and the search, which looks everywhere. */
@Composable
fun DiaryPage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    var pet by rememberSaveable { mutableStateOf(0L) }
    var kind by rememberSaveable { mutableStateOf<Kind?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val searching = shell.searching
    if (searching) {
        SearchBar(query, { query = it }) { shell.searching = false; query = "" }
        BackHandler { shell.searching = false; query = "" }
    } else MainBar("Diary")
    if (library.entries.isEmpty() && !searching) {
        Empty(Icons.Note, "Nothing written down yet", "Weight, visits, symptoms, treats, funny moments: whatever you want to find again.", if (library.pets.isEmpty()) "Add your first pet" else "Add an entry", Modifier.weight(1f)) {
            if (library.pets.isEmpty()) shell.go(Page.PetForm()) else shell.adding = 0
        }
        return@Column
    }
    // all of it beside the screen, so that the keyboard never waits; until there is something new, what was found before stays
    val index by produceState<SearchIndex?>(null, library, searching) { if (searching) value = withContext(Dispatchers.Default) { SearchIndex(library) } }
    val listed by produceState<Listed?>(null, library, index, query, pet, kind) {
        val hits = if (query.isBlank()) Hits(entries = library.entries) else index?.let { withContext(Dispatchers.Default) { it.find(query) } } ?: return@produceState
        val entries = if (pet == 0L && kind == null) hits.entries else withContext(Dispatchers.Default) { hits.entries.filter { (pet == 0L || it.petId == pet) && (kind == null || it.kind == kind) } }
        value = Listed(if (pet == 0L && kind == null) hits.copy(entries = entries) else Hits(entries = entries), if (query.isBlank() && pet == 0L && kind == null) "" else "$query $pet $kind")
    }
    Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
        PetChips(pet) { pet = it }
        val kinds = remember(library) { library.entries.mapTo(HashSet()) { it.kind }.sorted() }
        if (kinds.size > 1) ChipLine {
            for (k in kinds) Chip(k.label, kind == k, kindIcon(k)) { kind = if (kind == k) null else k }
        }
    }
    val shown = listed ?: return@Column
    if (shown.hits.nothing) Empty(Icons.Search, "Nothing found", if (query.isBlank()) "There is no entry like that." else "No entry, pet, plan, contact or food has these words.", modifier = Modifier.weight(1f))
    else EntryList(shown.hits.entries, Modifier.weight(1f), if (shown.asked.isNotEmpty() && shown.hits.entries.isNotEmpty()) count(shown.hits.entries.size, "entry", "entries") else null, top = shown.asked) { Others(shown.hits) }
}

/** What else a search has found, above the entries. */
private fun LazyListScope.Others(hits: Hits) {
    val row = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
    fun some(title: String, n: Int) { if (n > 0) item("found $title") { Section(title) } }
    some("Pets", hits.pets.size)
    items(hits.pets.take(5), { "pet ${it.id}" }) { Box(row) { PetRow(it) } }
    some("Planned", hits.plans.size)
    items(hits.plans.take(5), { "plan ${it.id}" }) { PlanRow(it, row) }
    some("Contacts", hits.vets.size)
    items(hits.vets.take(5), { "vet ${it.id}" }) { Card(row, 2.dp) { VetLines(it) } }
    some("Food", hits.foods.size)
    items(hits.foods.take(5), { "food ${it.id}" }) { food ->
        val shell = shell
        Card(row, 2.dp) { NavRow(food.name, parts(food.brand, library.stockLine(food, today)?.first), Icons.Bowl) { shell.go(Page.FoodForm(food.id)) } }
    }
}

/** Does something when the tab that is shown already is tapped again, and only then. */
@Composable
fun OnAgain(work: suspend () -> Unit) {
    val again = shell.nav.again
    var seen by rememberSaveable { mutableStateOf(again) }
    LaunchedEffect(again) {
        if (again == seen) return@LaunchedEffect
        seen = again
        work()
    }
}

@Composable
fun EntryList(entries: List<Entry>, modifier: Modifier = Modifier, head: String? = null, withPet: Boolean = true, top: String = "", before: LazyListScope.() -> Unit = {}) {
    val shell = shell
    val list = rememberSaveable(top, saver = LazyListState.Saver) { LazyListState() }
    OnAgain { list.animateScrollToItem(0) }
    val months by produceState<Map<String, List<Entry>>?>(null, entries) { value = withContext(Dispatchers.Default) { entries.groupBy { it.date.month() } } }
    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(bottom = 16.dp)) {
        before()
        if (head != null) item("head") { Section(head) }
        for ((month, all) in months.orEmpty()) {
            stickyHeader(month) { Section(month, Modifier.background(look.bg)) }
            items(all, { it.id }) { entry ->
                EntryRow(entry, Modifier.animateItem().padding(horizontal = 16.dp, vertical = 5.dp), withPet) { shell.go(Page.OneEntry(entry.id)) }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).background(look.surface2, CircleShape).heightIn(min = 52.dp).padding(end = 4.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
    ) {
        IconButton(Icons.Back, "Close search", onClick = onClose)
        BasicTextField(
            query, onChange, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search" }, textStyle = Type.label.copy(color = look.text), singleLine = true,
            cursorBrush = SolidColor(look.accent),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search everything", color = look.muted, style = Type.label)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) IconButton(Icons.Close, "Clear", tint = look.muted) { onChange("") }
    }
}
