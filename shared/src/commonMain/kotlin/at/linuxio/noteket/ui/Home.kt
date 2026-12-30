package at.linuxio.noteket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.HomePart
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.homeParts
import at.linuxio.noteket.logic.age
import at.linuxio.noteket.logic.away
import at.linuxio.noteket.logic.daysBetween
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.nextAnniversary
import at.linuxio.noteket.logic.ofMillis
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.stockLine
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.toAsk
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.toLocalTime
import at.linuxio.noteket.logic.trend
import at.linuxio.noteket.logic.vetToday
import at.linuxio.noteket.logic.weight
import at.linuxio.noteket.phone.words
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** A page that is one column and goes back to its top when its tab is tapped again. */
@Composable
fun TabColumn(between: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    OnAgain { scroll.animateScrollTo(0) }
    // the last of it is clear of where the page fades
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(between), content = content)
}

private val side = Modifier.padding(horizontal = Sizes.pad)

@Composable
fun HomePage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    val settings = settings
    MainBar("noteket", search = false)
    val here = library.pets.filter { it.present }
    val ids = here.map { it.id }.toSet()
    val open = library.plans.filter { it.open && it.petId in ids }
    if (library.pets.isEmpty()) return@Column Welcome()
    TabColumn(16.dp) {
        SearchEntry()
        HomeBanner()
        // of nothing there is nothing to count
        if (open.isNotEmpty()) Numbers(open)
        if (here.isNotEmpty()) Quick(
            listOf(Kind.WEIGHT, Kind.SYMPTOM, Kind.VET, Kind.NOTE).map { Tool(kindIcon(it), it.label) { shell.go(Page.EntryForm(it)) } } +
                Tool(Icons.Calendar, "Plan", "Plan something") { shell.go(Page.PlanForm(Kind.VET)) }, side,
        )
        for (part in settings.homeParts()) when (part) {
            HomePart.PETS -> PetCards(here)
            HomePart.TODAY -> { Today(open); AskToday(here) }
            HomePart.LOW -> if (settings.homeFood) Low(open)
            HomePart.WEIGHT -> if (settings.homeWeight) Concerns(here)
            HomePart.COMING -> if (settings.homeComing) Coming(here, open)
        }
        Lately(ids)
        BackupHint()
        BackupLine()
    }
}

/** Looks like the search, and leads to it. */
@Composable
private fun SearchEntry() {
    val shell = shell
    Row(
        side.fillMaxWidth().heightIn(min = 54.dp).tap(Shapes.round, look.surface) { shell.search() }.semantics { contentDescription = "Search" }.padding(horizontal = 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Pic(Icons.Search, look.muted, 22.dp)
        Text("Search everything", Modifier.clearAndSetSemantics { }, look.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** How much there is to do. What is late stands out; nothing else on this page does. */
@Composable
private fun Numbers(open: List<Plan>) = Row(side.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
    val today = today
    val now = now
    val late = open.count { it.overdue(now) }
    Number(open.count { it.due <= today }, if (late > 0) "due, $late of them late" else "due today", late > 0, Modifier.weight(1f))
    Number(open.count { it.due > today && it.due <= today.plusDays(7) }, "in the next seven days", false, Modifier.weight(1f))
}

@Composable
private fun Number(n: Int, text: String, strong: Boolean, modifier: Modifier) {
    val shell = shell
    Column(modifier.fillMaxHeight().tap(Shapes.round, if (strong) look.header else look.surface, if (strong) look.header.darker() else null) { shell.go(Page.Planner) }.padding(Sizes.pad)) {
        Text("$n", color = if (strong) Color.White else look.text, style = Type.figure)
        Text(text, color = if (strong) Color.White else look.muted, style = Type.muted)
    }
}

/** Up to five things that are done often, each one tap away. */
@Composable
fun Quick(tools: List<Tool>, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    // large letters need more room for a word
    for (tool in if (LocalDensity.current.fontScale > 1.25f) tools.take(3) else tools) {
        val source = remember { MutableInteractionSource() }
        val ground = eased(if (source.touched()) look.pressed else look.accentSoft)
        Column(
            Modifier.weight(1f).clickable(source, null, role = Role.Button, onClick = tool.onClick).semantics { contentDescription = tool.name },
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(56.dp).background(ground, RoundedCornerShape(18.dp)), Alignment.Center) { Pic(tool.icon, look.accentText) }
            Text(tool.text, Modifier.clearAndSetSemantics { }, look.text, style = Type.tag, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun Today(open: List<Plan>) {
    val shell = shell
    val today = today
    val now = now
    val due = open.filter { it.due <= today }.sortedByDescending { it.overdue(now) }
    Card(side, 2.dp, "To do today") {
        if (due.isEmpty()) Muted(if (open.isEmpty()) "Nothing planned. Reminders for medicine, care and appointments show up here." else "All done.", Modifier.padding(vertical = 6.dp))
        for (plan in due) PlanRow(plan, plain = true)
        if (open.isEmpty()) Button("Plan something", Modifier.fillMaxWidth().padding(top = 8.dp), Icons.Calendar) { shell.go(Page.PlanForm(Kind.VET)) }
    }
}

/** On the day of a visit: what one wanted to ask there. */
@Composable
private fun AskToday(pets: List<Pet>) {
    val library = library
    val today = today
    val some = remember(library, pets, today) { pets.filter { library.vetToday(it.id, today) }.flatMap { library.toAsk(it.id) } }
    if (some.isNotEmpty()) Card(side, 2.dp, "Ask the vet") { for (question in some) QuestionRow(question) }
}

@Composable
private fun Low(open: List<Plan>) {
    val shell = shell
    val library = library
    val today = today
    val low = remember(library, today) { library.foods.mapNotNull { food -> library.stockLine(food, today)?.takeIf { it.second }?.let { food to it.first } } }
    val used = remember(open, today) { open.mapNotNull { plan -> plan.stockLine(today)?.let { plan to it } } }
    if (low.isNotEmpty() || used.isNotEmpty()) Card(side, 2.dp, "Running low") {
        for ((plan, line) in used) NavRow(library.headline(plan), line, Icons.Pill, look.warn) { shell.go(Page.OnePlan(plan.id)) }
        for ((food, line) in low) NavRow(food.name, line, leading = { Cover(Owner.FOOD, food.id) { IconTile(Icons.Bowl, tint = look.warn) } }) { shell.go(Page.FoodForm(food.id)) }
    }
}

@Composable
private fun Concerns(pets: List<Pet>) {
    val shell = shell
    for (pet in pets) rememberTrend(pet)?.concern?.let { concern ->
        Box(side) { Notice(concern, Icons.Weight, title = "${pet.name}'s weight") { shell.go(Page.OnePet(pet.id, 2)) } }
    }
}

@Composable
private fun Coming(pets: List<Pet>, open: List<Plan>) {
    val shell = shell
    val today = today
    val coming = open.filter { it.due > today && it.due <= today.plusDays(45) }.take(6)
    val birthdays = pets.mapNotNull { pet -> pet.birthday?.let { pet to nextAnniversary(it, today) } }.filter { daysBetween(today, it.second) <= 14 }
    if (coming.isNotEmpty() || birthdays.isNotEmpty()) Card(side, 2.dp, "Coming up", "Show all", { shell.go(Page.Planner) }) {
        for ((pet, day) in birthdays) NavRow("${pet.name} turns ${day.year - pet.birthday!!.year}", day.away(today).replaceFirstChar(Char::uppercase), Icons.Cake) { shell.go(Page.OnePet(pet.id)) }
        for (plan in coming) PlanRow(plan, plain = true)
    }
}

/** The latest entries on a shelf that is pushed aside. */
@Composable
private fun Lately(ids: Set<Long>) {
    val shell = shell
    val library = library
    val today = today
    val recent = remember(library.entries, ids, today) { library.entries.asSequence().filter { it.petId in ids && it.date <= today }.take(10).toList() }
    // who has not written anything yet is told how, whatever was chosen
    if (recent.isEmpty()) Card(side, title = "Write down the first thing") {
        Muted("What does it weigh? When was it at the vet? Photos and papers can go with every entry.")
        Button("Add an entry", Modifier.fillMaxWidth(), Icons.Plus, primary = true) { shell.add() }
    } else if (settings.homeLately) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle("Lately", side, action = "Show all") { shell.go(Page.Diary) }
        Row(Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min).then(side), Arrangement.spacedBy(10.dp)) { for (entry in recent) ShelfItem(entry) }
    }
}

/** One entry on the shelf: its picture or what it is about, and below that its name and its day. */
@Composable
private fun ShelfItem(entry: Entry) {
    val shell = shell
    val library = library
    val pet = library.pet(entry.petId)
    val files = library.files(Owner.ENTRY, entry.id)
    Column(Modifier.width(132.dp).fillMaxHeight().tap(Shapes.round, look.surface) { shell.go(Page.OneEntry(entry.id)) }) {
        if (files.isNotEmpty()) Photo(files.first().file, 320, Modifier.fillMaxWidth().height(96.dp))
        else Hued(pet?.hue ?: 0) { Box(Modifier.fillMaxWidth().height(96.dp).background(look.tile(look.accent)), Alignment.Center) { Pic(kindIcon(entry.kind), look.accent, 36.dp) } }
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(2.dp)) {
            Text(entry.heading(settings.imperial), color = look.text, style = Type.muted.strong(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(parts(entry.date.near(today), pet?.name?.takeIf { library.pets.size > 1 }), color = look.muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Once there is something to lose: a word about the one thing the app cannot do by itself. */
@Composable
private fun BackupHint() {
    val shell = shell
    val memory by shell.app.store.memory.collectAsState()
    if (memory.hintRead || memory.backupAt == 0L || settings.backupFolder != null || library.entries.size < 15) return
    Card(side, title = "If this phone is lost") {
        Muted(words.lost)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Choose", Modifier.weight(1f), Icons.Folder) { shell.go(Page.BackupPage) }
            Button("Not now", Modifier.weight(1f)) { shell.app.store.memory { it.copy(hintRead = true) } }
        }
    }
}

@Composable
private fun Welcome() = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), Arrangement.Center) {
    val shell = shell
    Empty(Icons.Paw, "Who lives with you?", "Weight, vaccinations, vet visits, medicine, food, photos and reminders: everything about your pets in one place, and only on this phone.", "Add your first pet") {
        shell.go(Page.PetForm())
    }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { TextButton("Restore a backup instead") { shell.go(Page.BackupPage) } }
}

@Composable
private fun PetCards(pets: List<Pet>) {
    if (pets.isEmpty()) return
    val shell = shell
    if (pets.size == 1) {
        val pet = pets.single()
        Card(side, onClick = { shell.go(Page.OnePet(pet.id)) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Avatar(pet, 72.dp)
                Column(Modifier.weight(1f)) {
                    Text(pet.name, color = look.text, style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.age(today)))
                    WeightLine(pet)
                }
                Pic(Icons.Next, look.muted, 18.dp)
            }
        }
    } else Row(Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min).then(side), Arrangement.spacedBy(10.dp)) {
        for (pet in pets) Column(
            Modifier.width(132.dp).fillMaxHeight().tap(Shapes.round, look.surface) { shell.go(Page.OnePet(pet.id)) }.padding(14.dp),
            Arrangement.spacedBy(2.dp),
        ) {
            Avatar(pet, 52.dp)
            Text(pet.name, Modifier.padding(top = 8.dp), look.text, style = Type.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pet.age(today) ?: pet.kindOfAnimal, color = look.muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            WeightLine(pet)
        }
    }
}

@Composable
private fun WeightLine(pet: Pet) {
    val trend = rememberTrend(pet) ?: return
    Text(weight(trend.latest.value!!, settings.imperial), color = if (trend.concern != null) look.warn else look.text, style = Type.small.strong(), maxLines = 1)
}

@Composable
private fun HomeBanner() {
    val shell = shell
    val memory by shell.app.store.memory.collectAsState()
    val ask = rememberNotificationAsk { ok ->
        shell.mayNotify = ok
        if (!ok) shell.openNotificationSettings() else shell.run { shell.app.remind() }
    }
    when {
        memory.backupError.isNotEmpty() -> Banner("The last backup did not work. ${memory.backupError}", side, danger = true, action = "Look at it") { shell.go(Page.BackupPage) }
        library.plans.any { it.open && it.before.isNotEmpty() } && !shell.mayNotify ->
            Banner("Notifications are off, so nothing will remind you.", side, action = "Turn on") { ask() }
    }
}

/** At the end of the page: when everything was last put into safety. */
@Composable
private fun BackupLine() {
    val shell = shell
    val memory by shell.app.store.memory.collectAsState()
    val at = memory.backupAt.takeIf { it > 0 && memory.backupName.isNotEmpty() }?.let { LocalDateTime.ofMillis(it) }
    Row(side.fillMaxWidth().heightIn(min = 48.dp).tap { shell.go(Page.BackupPage) }.padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Pic(if (at != null) Icons.Shield else Icons.Backup, look.muted, 18.dp)
        Muted(if (at != null) "Backed up ${at.toLocalDate().near2(today)} at ${at.toLocalTime().text()}" else "No backup yet", Modifier.weight(1f))
    }
}

private fun LocalDate.near2(today: LocalDate) = when (daysBetween(this, today)) {
    0L -> "today"
    1L -> "yesterday"
    else -> "on ${text()}"
}

// ---- the sheet behind the plus sign ----

/** What the sheet was opened with; it still says so while it goes. */
private data class Adding(val petId: Long, val day: String, val shared: List<Attachment>, val unread: Int)

@Composable
fun AddSheet() {
    val shell = shell
    val library = library
    val today = today
    fun go(page: Page) {
        shell.adding = null
        shell.addingDay = ""
        shell.go(page)
    }
    BottomSheet(
        shell.adding?.let { Adding(it, shell.addingDay, shell.shared, shell.unread) },
        { (petId, day, shared, unread) ->
            if (shared.isNotEmpty()) "What ${if (shared.size == 1) "is this" else "are these"} about?" + if (unread > 0) " ($unread could not be taken)" else ""
            else listOfNotNull("Add", library.pet(petId)?.let { "for ${it.name}" }, day.ifEmpty { null }?.let { LocalDate.parse(it) }?.takeIf { it != today }?.let { "on ${it.near(today)}" }).joinToString(" ")
        },
        { shell.adding = null; shell.addingDay = ""; shell.shared = emptyList() },
    ) { (petId, day, shared) ->
        val past = day.isEmpty() || LocalDate.parse(day) <= today
        val ahead = day.isEmpty() || LocalDate.parse(day) >= today
        val plan = Tile(Icons.Calendar, "Appointment or reminder", "Once, or again and again") { go(Page.PlanForm(Kind.VET, petId = petId, day = day)) }
        // what somebody looks at the planner for comes first there
        val planning = shell.nav.top.page == Page.Planner
        val tiles = buildList {
            if (library.pets.isNotEmpty()) {
                if (ahead && planning) add(plan)
                if (past) for (kind in Kind.entries) add(Tile(kindIcon(kind), kind.label, kindHint(kind)) { go(Page.EntryForm(kind, petId = petId, day = day)) })
                if (ahead && !planning) add(plan)
                if (ahead) add(Tile(Icons.Ask, "Question for the vet", "Kept for the next visit") { go(Page.QuestionForm(petId = petId)) })
                if (ahead && day.isEmpty()) add(Tile(Icons.Box, "Food", "What it gets, and how long it lasts") { go(Page.FoodForm(petId = petId)) })
            }
            if (shared.isEmpty() && day.isEmpty() && petId == 0L) add(Tile(Icons.Paw, "Pet", "Somebody new") { go(Page.PetForm()) })
        }
        Column(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
            for (line in tiles.chunked(2)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                for (tile in line) AddTile(tile, Modifier.weight(1f))
                if (line.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private class Tile(val icon: ImageVector, val name: String, val hint: String, val onClick: () -> Unit)

/** Something that can be added. */
@Composable
private fun AddTile(tile: Tile, modifier: Modifier) = Column(modifier.fillMaxHeight().tap(Shapes.round, look.surface, onTap = tile.onClick).padding(14.dp), Arrangement.spacedBy(2.dp)) {
    IconTile(tile.icon)
    // large words are not broken in the middle: "Vaccination" has to fit in half a phone
    Text(tile.name, Modifier.padding(top = 6.dp), look.text, style = Type.row.atMost(20.dp))
    Text(tile.hint, color = look.muted, style = Type.small)
}

/** What one writes down there. */
private fun kindHint(kind: Kind) = when (kind) {
    Kind.WEIGHT -> "And how it looks"
    Kind.VET -> "What was found and done"
    Kind.VACCINE -> "And until when it protects"
    Kind.PARASITE -> "Worms, ticks and fleas"
    Kind.MEDICINE -> "What it was given"
    Kind.SYMPTOM -> "What you have noticed"
    Kind.MEASURE -> "Temperature, breaths, sugar"
    Kind.FOOD -> "How it eats, and treats"
    Kind.CARE -> "Nails, coat, teeth, ears"
    Kind.HEAT -> "From when until when"
    Kind.PURCHASE -> "And what it cost"
    Kind.NOTE -> "A moment, with pictures"
}
