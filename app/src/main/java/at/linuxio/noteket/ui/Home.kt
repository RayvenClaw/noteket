package at.linuxio.noteket.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.logic.age
import at.linuxio.noteket.logic.away
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.nextAnniversary
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.stockLine
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.trend
import at.linuxio.noteket.logic.weight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A page that is one column and goes back to its top when its tab is tapped again. */
@Composable
fun TabColumn(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    OnAgain { scroll.animateScrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = Sizes.pad), Arrangement.spacedBy(14.dp), content = content)
}

private val side = Modifier.padding(horizontal = 16.dp)

@Composable
fun HomePage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    val now = now
    val today = today
    val settings = settings
    MainBar("noteket")
    HomeBanner()
    val here = library.pets.filter { it.present }
    val ids = here.map { it.id }.toSet()
    val open = library.plans.filter { it.open && it.petId in ids }
    val due = open.filter { it.due <= today }.sortedByDescending { it.overdue(now) }
    val coming = open.filter { it.due > today && it.due <= today.plusDays(45) }.take(6)
    TabColumn {
        if (library.pets.isEmpty()) {
            Welcome()
            return@TabColumn
        }
        PetCards(here)
        Card(side.animateContentSize(tween(Motion.STATE, easing = Motion.rest)), 2.dp) {
            CardHead("To do today")
            if (due.isEmpty()) Muted(if (open.isEmpty()) "Nothing planned. Reminders for medicine, care and appointments show up here." else "All done.", Modifier.padding(vertical = 6.dp))
            for (plan in due) PlanRow(plan, plain = true)
            if (open.isEmpty()) Button("Plan something", Modifier.fillMaxWidth().padding(top = 8.dp), Icons.Calendar) { shell.go(Page.PlanForm(Kind.VET)) }
        }
        val low = if (!settings.homeFood) emptyList() else library.foods.mapNotNull { food -> library.stockLine(food, today)?.takeIf { it.second }?.let { food to it.first } }
        if (low.isNotEmpty()) Card(side, 2.dp) {
            Heading("Running low")
            for ((food, line) in low) NavRow(food.name, line, Icons.Bowl, look.warn) { shell.go(Page.FoodForm(food.id)) }
        }
        val concerns = if (settings.homeWeight) here.mapNotNull { pet -> rememberTrend(pet)?.concern?.let { pet to it } } else emptyList()
        for ((pet, concern) in concerns) Box(side) { Notice(concern, Icons.Weight, title = "${pet.name}'s weight") { shell.go(Page.OnePet(pet.id, 2)) } }
        val birthdays = here.mapNotNull { pet -> pet.birthday?.let { pet to nextAnniversary(it, today) } }.filter { ChronoUnit.DAYS.between(today, it.second) <= 14 }
        if (settings.homeComing && (coming.isNotEmpty() || birthdays.isNotEmpty())) Card(side, 2.dp) {
            CardHead("Coming up", "Show all") { shell.go(Page.Planner) }
            for ((pet, day) in birthdays) NavRow("${pet.name} turns ${day.year - pet.birthday!!.year}", day.away(today).replaceFirstChar(Char::uppercase), Icons.Cake) { shell.go(Page.OnePet(pet.id)) }
            for (plan in coming) PlanRow(plan, plain = true)
        }
        val recent = remember(library.entries, ids, today) { library.entries.asSequence().filter { it.petId in ids && it.date <= today }.take(4).toList() }
        // who has not written anything yet is told how, whatever was chosen
        if (settings.homeLately || recent.isEmpty()) Column(side, Arrangement.spacedBy(8.dp)) {
            if (recent.isNotEmpty()) CardHead("Lately", "Show all") { shell.go(Page.Diary) }
            for (entry in recent) EntryRow(entry) { shell.go(Page.OneEntry(entry.id)) }
            if (recent.isEmpty()) Card { Heading("Write down the first thing"); Muted("What does it weigh? When was it at the vet? Photos and papers can go with every entry."); Button("Add an entry", Modifier.fillMaxWidth(), Icons.Plus, primary = true) { shell.adding = 0 } }
        }
        BackupHint()
        BackupLine()
    }
}

/** Once there is something to lose: a word about the one thing the app cannot do by itself. */
@Composable
private fun BackupHint() {
    val shell = shell
    val memory by shell.app.store.memory.collectAsState()
    if (memory.hintRead || memory.backupAt == 0L || settings.backupFolder != null || library.entries.size < 15) return
    Card(side) {
        Heading("If this phone is lost")
        Muted("Your backups lie on this phone only. Choose a folder on a memory card, or one that is copied to your computer, and they are safe there as well.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Choose", Modifier.weight(1f), Icons.Folder) { shell.go(Page.BackupPage) }
            Button("Not now", Modifier.weight(1f)) { shell.app.store.memory { it.copy(hintRead = true) } }
        }
    }
}

@Composable
private fun Welcome() {
    val shell = shell
    Empty(Icons.Paw, "Who lives with you?", "Weight, vaccinations, vet visits, medicine, food, photos and reminders: everything about your pets in one place, and only on this phone.", "Add your first pet") {
        shell.go(Page.PetForm())
    }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { TextButton("Restore a backup instead") { shell.go(Page.BackupPage) } }
}

@Composable
private fun PetCards(pets: List<Pet>) {
    val shell = shell
    if (pets.size == 1) {
        val pet = pets.single()
        Card(side, onClick = { shell.go(Page.OnePet(pet.id)) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Avatar(pet, 72.dp)
                Column(Modifier.weight(1f)) {
                    Text(pet.name, color = look.text, style = Type.main.strong(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.age(today)))
                    WeightLine(pet)
                }
                Pic(Icons.Next, look.muted, 18.dp)
            }
        }
    } else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
        for (pet in pets) Column(
            Modifier.width(148.dp).heightIn(min = 176.dp).tap(RoundedCornerShape(Sizes.card), look.surface) { shell.go(Page.OnePet(pet.id)) }.padding(14.dp),
            Arrangement.spacedBy(2.dp),
        ) {
            Avatar(pet, 64.dp)
            Text(pet.name, Modifier.padding(top = 8.dp), look.text, style = Type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pet.age(today) ?: pet.kindOfAnimal, color = look.muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        shell.mayNotify = shell.app.notices.allowed()
        if (!ok) shell.openNotificationSettings() else shell.run { shell.app.remind() }
    }
    when {
        memory.backupError.isNotEmpty() -> Banner("The last backup did not work. ${memory.backupError}", danger = true, action = "Look at it") { shell.go(Page.BackupPage) }
        library.plans.any { it.open && it.before.isNotEmpty() } && !shell.mayNotify ->
            Banner("Notifications are off, so nothing will remind you.", action = "Turn on") {
                if (android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) else shell.openNotificationSettings()
            }
    }
}

/** At the end of the page: when everything was last put into safety. */
@Composable
private fun BackupLine() {
    val shell = shell
    val memory by shell.app.store.memory.collectAsState()
    val at = memory.backupAt.takeIf { it > 0 && memory.backupName.isNotEmpty() }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
    Row(side.fillMaxWidth().heightIn(min = 48.dp).tap { shell.go(Page.BackupPage) }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Pic(if (at != null) Icons.Shield else Icons.Backup, look.accent, 20.dp)
        Muted(if (at != null) "Backed up ${at.toLocalDate().near2(today)} at ${at.toLocalTime().text()}" else "No backup yet", Modifier.weight(1f))
    }
}

private fun java.time.LocalDate.near2(today: java.time.LocalDate) = when (ChronoUnit.DAYS.between(this, today)) {
    0L -> "today"
    1L -> "yesterday"
    else -> "on ${text()}"
}

// ---- the sheet behind the plus sign ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet() {
    val shell = shell
    val petId = shell.adding ?: return
    val library = library
    val day = shell.addingDay
    fun go(page: Page) {
        shell.adding = null
        shell.addingDay = ""
        shell.go(page)
    }
    ModalBottomSheet(
        { shell.adding = null; shell.addingDay = ""; shell.shared = emptyList() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = look.bg, scrimColor = look.overlay,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 12.dp).size(36.dp, 4.dp).background(look.borderControl, CircleShape)) },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            val pet = library.pet(petId)
            Text(
                if (shell.shared.isNotEmpty()) "What ${if (shell.shared.size == 1) "is this" else "are these"} about?" else listOfNotNull("Add", pet?.let { "for ${it.name}" }, day.ifEmpty { null }?.let { LocalDate.parse(it) }?.takeIf { it != today }?.let { "on ${it.near(today)}" }).joinToString(" "),
                Modifier.padding(start = 20.dp, bottom = 12.dp), look.text, style = Type.bar.strong(),
            )
            // large letters need more room for a word
            val columns = if (LocalDensity.current.fontScale > 1.25f) 3 else 4
            for (line in Kind.entries.chunked(columns)) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                for (kind in line) Column(
                    Modifier.weight(1f).heightIn(min = 92.dp).tap(RoundedCornerShape(12.dp)) { go(Page.EntryForm(kind, petId = petId, day = day)) }.padding(vertical = 8.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                ) { KindTile(kind) }
            }
            if (shell.shared.isEmpty() && day.isEmpty()) {
                Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(look.border))
                SheetRow(Icons.Calendar, "Appointment or reminder", "Vet, medicine, care, once or again and again") { go(Page.PlanForm(Kind.VET, petId = petId)) }
                SheetRow(Icons.Box, "Food", "What it gets, how much, and when it runs out") { go(Page.FoodForm(petId = petId)) }
                if (petId == 0L) SheetRow(Icons.Paw, "Pet", "Somebody new") { go(Page.PetForm()) }
            }
        }
    }
}

/** A kind of entry with its picture, to tap on. */
@Composable
fun KindTile(kind: Kind) {
    Badge(kindIcon(kind))
    Text(kind.label, color = look.text, style = Type.tag, textAlign = TextAlign.Center, maxLines = 2)
}

@Composable
fun SheetRow(icon: ImageVector, text: String, hint: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(RoundedCornerShape(0.dp), onTap = onClick).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
) {
    Pic(icon, look.accent)
    Column(Modifier.weight(1f)) {
        Text(text, color = look.text, style = Type.row)
        if (hint != null) Text(hint, color = look.muted, style = Type.small)
    }
}
