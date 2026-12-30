package at.linuxio.noteket.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.logic.Hits
import at.linuxio.noteket.logic.SearchIndex
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.month
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.stockLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [asked] is what it answers: another question is seen from its top. */
internal class Listed(val hits: Hits, val asked: String)

/** All that has happened, newest first; and the search, which looks everywhere. */
@Composable
fun DiaryPage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    var petAsked by rememberSaveable { mutableStateOf(0L) }
    var kindAsked by rememberSaveable { mutableStateOf<Kind?>(null) }
    val kinds = remember(library.entries) { library.entries.mapTo(HashSet()) { it.kind }.sorted() }
    // what was deleted meanwhile cannot be asked for any more: its chip is gone, and nothing would lead out of an empty list
    val pet = if (library.pet(petAsked) != null) petAsked else 0L
    val kind = kindAsked?.takeIf { it in kinds }
    var query by rememberSaveable { mutableStateOf("") }
    val searching = shell.searching
    if (searching) {
        SearchBar(query, { query = it }) { shell.searching = false; query = "" }
        BackHandler { shell.searching = false; query = "" }
    } else MainBar("Diary")
    AddsFor(pet)
    if (library.entries.isEmpty() && !searching) {
        Empty(Icons.Note, "Nothing written down yet", "Weight, visits, symptoms, treats, funny moments: whatever you want to find again.", if (library.pets.isEmpty()) "Add your first pet" else "Add an entry", Modifier.weight(1f)) {
            if (library.pets.isEmpty()) shell.go(Page.PetForm()) else shell.add()
        }
        return@Column
    }
    val imperial = settings.imperial
    // all of it beside the screen, so that the keyboard never waits; until there is something new, what was found before stays
    val index by produceState<SearchIndex?>(null, library, searching, imperial) { if (searching) value = shell.index.let { old -> withContext(Dispatchers.Default) { SearchIndex(library, imperial, old) } }.also { shell.index = it } }
    val all = query.isBlank() && pet == 0L && kind == null
    val asked = if (all) "" else "$query $pet $kind"
    // whoever comes back finds the list as it was, without an empty page before
    val first = remember { if (all) Listed(Hits(entries = library.entries), "") else shell.listed?.takeIf { it.asked == asked } }
    val listed by produceState(first, library, index, query, pet, kind) {
        val hits = if (query.isBlank()) Hits(entries = library.entries) else index?.let { withContext(Dispatchers.Default) { it.find(query) } } ?: return@produceState
        val entries = if (pet == 0L && kind == null) hits.entries else withContext(Dispatchers.Default) { hits.entries.filter { (pet == 0L || it.petId == pet) && (kind == null || it.kind == kind) } }
        value = Listed(if (pet == 0L && kind == null) hits.copy(entries = entries) else Hits(entries = entries), asked).also { shell.listed = it }
    }
    Column(Modifier.padding(top = 5.dp), Arrangement.spacedBy(8.dp)) {
        PetChips(pet) { petAsked = it }
        if (kinds.size > 1) ChipLine {
            for (k in kinds) Chip(k.label, kind == k, kindIcon(k)) { kindAsked = if (kind == k) null else k }
        }
    }
    val shown = listed ?: return@Column
    if (shown.hits.nothing) Empty(Icons.Search, "Nothing found", if (query.isBlank()) "There is no entry like that." else "No entry, pet, plan, question, contact or food has these words.", modifier = Modifier.weight(1f))
    else EntryList(shown.hits.entries, Modifier.weight(1f), if (shown.asked.isNotEmpty() && shown.hits.entries.isNotEmpty()) count(shown.hits.entries.size, "entry", "entries") else null, top = shown.asked) { Others(shown.hits) }
}

/** What the plus sign means while this page shows only some of all: for this pet, and on that day. */
@Composable
fun AddsFor(pet: Long, day: String = "") {
    val shell = shell
    DisposableEffect(pet, day) {
        shell.addFor = pet
        shell.addOn = day
        onDispose { shell.addFor = 0; shell.addOn = "" }
    }
}

/** Where a row of a list lies. */
val inList = Modifier.padding(horizontal = Sizes.edge)

/** Rows that lie on one card together. The row is told whether it is the first and the last of them. */
fun <T> LazyListScope.rows(all: List<T>, key: (T) -> Any, type: Any? = null, row: @Composable (T, Boolean, Boolean) -> Unit) =
    items(all.size, { key(all[it]) }, { type }) { row(all[it], it == 0, it == all.lastIndex) }

/** What else a search has found, above the entries. */
private fun LazyListScope.Others(hits: Hits) {
    fun title(name: String, n: Int) { if (n > 0) item("found $name") { Section(name) } }
    if (hits.instead.isNotEmpty()) item("instead") {
        val typed = hits.instead.keys.joinToString(" or ") { "“$it”" }
        Muted("Nothing has $typed. This has ${hits.instead.values.joinToString(" and ") { some -> some.take(3).joinToString(" or ") { "“$it”" } }}.", inList.padding(horizontal = 6.dp, vertical = 8.dp))
    }
    title("Pets", hits.pets.size)
    rows(hits.pets.take(5), { "pet ${it.id}" }) { pet, first, last -> PetRow(pet, inList, first, last) }
    title("Planned", hits.plans.size)
    rows(hits.plans.take(5), { "plan ${it.id}" }) { plan, first, last -> PlanRow(plan, inList, first = first, last = last) }
    title("Questions for the vet", hits.questions.size)
    if (hits.questions.isNotEmpty()) item("questions") { Card(inList, 2.dp) { for (question in hits.questions.take(5)) QuestionRow(question) } }
    title("Contacts", hits.vets.size)
    items(hits.vets.take(5), { "vet ${it.id}" }) { Card(inList.padding(bottom = 10.dp), 2.dp) { VetLines(it) } }
    title("Food", hits.foods.size)
    if (hits.foods.isNotEmpty()) item("foods") {
        val shell = shell
        Card(inList, 2.dp) { for (food in hits.foods.take(5)) NavRow(food.name, parts(food.brand, library.stockLine(food, today)?.first), leading = { Cover(Owner.FOOD, food.id) { IconTile(Icons.Bowl) } }) { shell.go(Page.FoodForm(food.id)) } }
    }
}

/** So few entries take no time that anybody could notice. */
private const val AT_ONCE = 500

private fun byMonth(entries: List<Entry>) = entries.groupBy { it.date.month() }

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
    val first = remember { shell.monthsOf(entries) ?: if (entries.size <= AT_ONCE) byMonth(entries).also { shell.keepMonths(entries, it) } else null }
    val months by produceState(first, entries) {
        value = shell.monthsOf(entries) ?: withContext(Dispatchers.Default) { byMonth(entries) }.also { shell.keepMonths(entries, it) }
    }
    // read here and not in the list, so that it cannot become another one while the list is measured; and a list without
    // its entries would forget how far it was scrolled
    val groups = months ?: return
    val long by remember(list) { derivedStateOf { list.layoutInfo.run { totalItemsCount > 4 * visibleItemsInfo.size } } }
    Box(modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
        before()
        if (head != null) item("head") { Section(head) }
        for ((month, all) in groups) {
            stickyHeader(month, "month") { Section(month, Modifier.background(look.bg)) }
            rows(all, { it.id }, "entry") { entry, first, last -> EntryRow(entry, inList, first, last, withPet) { shell.go(Page.OneEntry(entry.id)) } }
        }
    }
        if (entries.size > 30 && groups.isNotEmpty() && long) Handle(list, groups, Modifier.align(Alignment.TopEnd))
    }
}

/** A handle at the edge that leads anywhere in a long list at once, and says which month that is. It is there while the list moves. */
@Composable
private fun Handle(list: LazyListState, months: Map<String, List<Entry>>, modifier: Modifier) = BoxWithConstraints(modifier.fillMaxHeight().width(48.dp)) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // where each month begins, among all that lies in the list
    val starts = remember(months) { var at = 0; months.map { (month, all) -> (at to month).also { at += all.size + 1 } } }
    val mine = remember(months) { months.values.sumOf { it.size + 1 } }
    var held by remember { mutableStateOf<Float?>(null) }
    var shown by remember { mutableStateOf(false) }
    val moves = list.isScrollInProgress || held != null
    LaunchedEffect(moves) { if (moves) shown = true else { delay(1400); shown = false } }
    val seen by animateFloatAsState(if (shown) 1f else 0f, Motion.even(Motion.STATE), label = "seen")
    if (seen == 0f && !shown) return@BoxWithConstraints
    val room = constraints.maxHeight - with(LocalDensity.current) { 48.dp.toPx() }
    val month by remember(starts) {
        derivedStateOf { (list.firstVisibleItemIndex - (list.layoutInfo.totalItemsCount - mine)).let { at -> starts.lastOrNull { it.first <= at } ?: starts.first() }.second }
    }
    LaunchedEffect(month) { if (held != null) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    fun lead(to: Float) {
        val share = (to / room).coerceIn(0f, 1f)
        held = share * room
        scope.launch { list.scrollToItem((share * (list.layoutInfo.totalItemsCount - 1)).toInt()) }
    }
    val y = { held ?: (room * list.firstVisibleItemIndex / (list.layoutInfo.totalItemsCount - list.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, room) }
    Box(
        Modifier.offset { IntOffset(0, y().toInt()) }.size(48.dp).graphicsLayer { alpha = seen }.clearAndSetSemantics { }
            .pointerInput(months) {
                awaitEachGesture {
                    // from the first touch on, not only once the finger moves: a handle one rests on must not go away
                    val down = awaitFirstDown()
                    down.consume()
                    held = y()
                    try {
                        verticalDrag(down.id) { lead((held ?: 0f) + it.positionChange().y); it.consume() }
                    } finally {
                        held = null
                    }
                }
            },
        Alignment.CenterEnd,
    ) {
        val wide by animateDpAsState(if (held != null) 12.dp else 6.dp, Motion.even(Motion.TOUCH), label = "wide")
        Box(Modifier.padding(end = 6.dp).size(wide, 40.dp).background(eased(if (held != null) look.accent else look.borderControl), CircleShape))
    }
    if (held != null) Text(
        month, Modifier.offset { IntOffset(-140.dp.roundToPx(), y().toInt() + 4.dp.roundToPx()) }.wrapContentWidth(Alignment.End, unbounded = true).widthIn(min = 120.dp)
            .background(look.accent, CircleShape).padding(horizontal = 16.dp, vertical = 9.dp),
        look.onAccent, style = Type.tab.strong(), maxLines = 1, textAlign = TextAlign.Center,
    )
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Sizes.edge).padding(top = 8.dp, bottom = 5.dp).background(look.surface, Shapes.round).heightIn(min = 54.dp).padding(horizontal = 4.dp),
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
