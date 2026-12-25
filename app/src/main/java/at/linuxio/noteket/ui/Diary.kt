package at.linuxio.noteket.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.month
import at.linuxio.noteket.logic.search

/** All that has happened, newest first. */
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
    val found = remember(library, query, pet, kind) {
        library.search(query).filter { (pet == 0L || it.petId == pet) && (kind == null || it.kind == kind) }
    }
    if (library.entries.isEmpty()) {
        Empty(Icons.Note, "Nothing written down yet", "Weight, visits, symptoms, treats, funny moments: whatever you want to find again.", if (library.pets.isEmpty()) "Add your first pet" else "Add an entry", Modifier.weight(1f)) {
            if (library.pets.isEmpty()) shell.go(Page.PetForm()) else shell.adding = 0
        }
        return@Column
    }
    Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
        PetChips(pet) { pet = it }
        val kinds = remember(library) { Kind.entries.filter { k -> library.entries.any { it.kind == k } } }
        if (kinds.size > 1) ChipLine {
            for (k in kinds) Chip(k.label, kind == k, kindIcon(k)) { kind = if (kind == k) null else k }
        }
    }
    if (found.isEmpty()) Empty(Icons.Search, "Nothing found", "There is no entry like that.", modifier = Modifier.weight(1f))
    else EntryList(found, Modifier.weight(1f), if (query.isBlank() && pet == 0L && kind == null) null else count(found.size, "entry", "entries"))
}

@Composable
fun EntryList(entries: List<Entry>, modifier: Modifier = Modifier, head: String? = null, withPet: Boolean = true) {
    val shell = shell
    val list = rememberLazyListState()
    val again = shell.nav.again
    LaunchedEffect(again) { if (again > 0) list.animateScrollToItem(0) }
    val months = remember(entries) { entries.groupBy { it.date.month() } }
    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(bottom = 16.dp)) {
        if (head != null) item { Section(head) }
        for ((month, all) in months) {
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
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search all entries", color = look.muted, style = Type.label)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) IconButton(Icons.Close, "Clear", tint = look.muted) { onChange("") }
    }
}
