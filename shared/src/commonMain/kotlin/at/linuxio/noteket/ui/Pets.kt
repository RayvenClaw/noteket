package at.linuxio.noteket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Measure
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Sex
import at.linuxio.noteket.logic.Trend
import at.linuxio.noteket.logic.active
import at.linuxio.noteket.logic.age
import at.linuxio.noteket.logic.away
import at.linuxio.noteket.logic.daysBetween
import at.linuxio.noteket.logic.fact
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.humanYears
import at.linuxio.noteket.logic.kcalPerDay
import at.linuxio.noteket.logic.minusMonths
import at.linuxio.noteket.logic.minusYears
import at.linuxio.noteket.logic.nextAnniversary
import at.linuxio.noteket.logic.nextHeat
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.stockLine
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.trend
import at.linuxio.noteket.logic.weight
import at.linuxio.noteket.logic.weightChange
import kotlinx.coroutines.launch

/** How its weight goes, worked out once and not each time something is drawn. */
@Composable
fun rememberTrend(pet: Pet): Trend? {
    val library = library
    val today = today
    return remember(library.entries, pet, today) { library.trend(pet, today) }
}

/** Everybody, and what is about all of them. */
@Composable
fun PetsPage() = Column(Modifier.fillMaxSize()) {
    val shell = shell
    val library = library
    var ordering by rememberSaveable { mutableStateOf(false) }
    MainBar("Pets")
    if (library.pets.isEmpty()) {
        Empty(Icons.Paw, "Nobody here yet", "Dogs, cats, rabbits, birds, fish, tortoises: every pet gets a page of its own.", "Add your first pet", Modifier.weight(1f)) { shell.go(Page.PetForm()) }
        return@Column
    }
    val side = Modifier.padding(horizontal = 16.dp)
    TabColumn {
        val groups = library.pets.groupBy { if (it.present) 0 else if (it.died != null) 2 else 1 }
        for ((i, title) in listOf("", "Moved away", "Remembered").withIndex()) {
            val some = groups[i] ?: continue
            Column(side, Arrangement.spacedBy(10.dp)) {
                if (title.isNotEmpty()) Text(title, Modifier.padding(top = 6.dp), look.muted, style = Type.muted.strong())
                for ((at, pet) in some.withIndex()) if (ordering) OrderRow(pet, at > 0, at < some.lastIndex) { by ->
                    val new = library.pets.toMutableList().apply { val a = indexOf(pet); val b = indexOf(some[at + by]); this[a] = some[at + by]; this[b] = pet }
                    shell.run { shell.repo.order(new) }
                } else PetRow(pet)
            }
        }
        Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Button("Add a pet", Modifier.weight(1.4f), Icons.Plus) { shell.go(Page.PetForm()) }
            if (library.pets.size > 1) Button(if (ordering) "Done" else "Order", Modifier.weight(1f), if (ordering) Icons.Check else Icons.Sort) { ordering = !ordering }
        }
        Card(side, 2.dp) {
            Heading("Around your pets")
            NavRow("Vets and contacts", "Numbers and addresses, also for an emergency", Icons.Call) { shell.go(Page.Vets) }
            NavRow("Food cupboard", "What there is, and how long it will do", Icons.Box) { shell.go(Page.Foods) }
            NavRow("Expenses", "By month, pet and purpose", Icons.Wallet) { shell.go(Page.Costs) }
            NavRow("Report for the vet or a sitter", "A PDF with what you choose", Icons.Doc) { shell.go(Page.Report()) }
        }
    }
}

@Composable
fun PetRow(pet: Pet) {
    val shell = shell
    Row(
        Modifier.fillMaxWidth().tap(RoundedCornerShape(Sizes.card), look.surface) { shell.go(Page.OnePet(pet.id)) }.padding(14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Avatar(pet, 60.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(pet.name, color = look.text, style = Type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.age(today)), color = look.muted, style = Type.small)
            if (pet.died != null) Text(parts(pet.birthday?.text(), pet.died.text(), by = " – "), color = look.muted, style = Type.small)
        }
        rememberTrend(pet)?.let { Text(weight(it.latest.value!!, settings.imperial), color = look.muted, style = Type.muted.strong()) }
        Pic(Icons.Next, look.muted, 18.dp)
    }
}

@Composable
private fun OrderRow(pet: Pet, up: Boolean, down: Boolean, onMove: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sizes.card)).background(look.surface).padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Avatar(pet, 44.dp)
    Text(pet.name, Modifier.weight(1f), look.text, style = Type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
    IconButton(Icons.Up, "Move ${pet.name} up", enabled = up) { onMove(-1) }
    IconButton(Icons.Down, "Move ${pet.name} down", enabled = down) { onMove(1) }
}

private val petTabs = listOf("Overview", "Diary", "Weight", "Health", "Food", "Pictures")

/** One pet, with all that is known about it. */
@Composable
fun PetPage(id: Long, start: Int) {
    val shell = shell
    val library = library
    val pet = library.pet(id) ?: return
    val pager = rememberPagerState(start) { petTabs.size }
    val scope = rememberCoroutineScope()
    val turner = remember { Turner() }
    // a finger takes the next page along; a tap turns to the one it names, without those in between
    fun turn(to: Int) {
        val from = pager.currentPage
        if (to != from) scope.launch { pager.scrollToPage(to); turner.from(if (to > from) 1 else -1) }
    }
    Hued(pet.hue) {
        Column(Modifier.fillMaxSize()) {
            TopBar(pet.name, { shell.back() }) {
                IconButton(Icons.Share, "Make a report") { shell.go(Page.Report(id)) }
                IconButton(Icons.Edit, "Edit ${pet.name}") { shell.go(Page.PetForm(id)) }
                if (pet.present) IconButton(Icons.Plus, "Add for ${pet.name}") { shell.adding = id }
            }
            Tabs(petTabs, pager.targetPage, ::turn)
            HorizontalPager(pager, Modifier.weight(1f).turns(turner), verticalAlignment = Alignment.Top) { page ->
                when (page) {
                    0 -> Overview(pet) { turn(2) }
                    1 -> {
                        val entries = library.entriesOf(id)
                        if (entries.isEmpty()) Empty(Icons.Note, "Nothing about ${pet.name} yet", "Whatever you want to find again.", "Add an entry") { shell.adding = id }
                        else EntryList(entries, Modifier.padding(top = 6.dp), withPet = false)
                    }
                    2 -> WeightTab(pet)
                    3 -> HealthTab(pet)
                    4 -> FoodTab(pet)
                    5 -> PicturesTab(pet)
                }
            }
        }
    }
}

@Composable
private fun TabPage(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.pad), Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun Overview(pet: Pet, onWeight: () -> Unit) = TabPage {
    val shell = shell
    val library = library
    val today = today
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(if (pet.photo != null) Modifier.tap(RoundedCornerShape(50)) { shell.go(Page.Viewer(listOf(pet.photo))) }.semantics { contentDescription = "Picture of ${pet.name}" } else Modifier) { Avatar(pet, 104.dp) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(pet.name, color = look.text, style = Type.main.strong())
            Muted(parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.sex.takeIf { it != Sex.UNKNOWN }?.label))
            pet.age(today)?.let { Label(if (pet.died != null) "Lived $it" else it) }
            pet.humanYears(today)?.let { Muted("about $it in human years") }
        }
    }
    if (pet.present) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        for (kind in listOf(Kind.WEIGHT, Kind.NOTE, Kind.SYMPTOM, Kind.VET)) Column(
            Modifier.weight(1f).tap(RoundedCornerShape(12.dp), label = "Add") { shell.go(Page.EntryForm(kind, petId = pet.id)) }.padding(vertical = 8.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) { KindTile(kind) }
    }
    if (pet.died != null) Notice("${pet.name} died on ${pet.died.text()}. Everything stays here.", Icons.Heart)
    if (pet.allergies.isNotBlank()) Notice(pet.allergies, Icons.Alert, danger = true, title = "Allergies")
    if (pet.conditions.isNotBlank()) Notice(pet.conditions, Icons.Pulse, title = "Conditions")
    rememberTrend(pet)?.let { trend ->
        Card(onClick = onWeight) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Text(weight(trend.latest.value!!, settings.imperial), color = look.text, style = Type.figure)
                    Muted(parts(trend.change?.let { weightChange(it, settings.imperial) }, trend.latest.date.away(today)))
                }
                val points = library.weights(pet.id).takeLast(20).map { Point(it.date, it.value!!) }
                if (points.size > 1) LineChart(points, { "" }, Modifier.weight(1f), 56.dp, bare = true)
            }
            if (trend.concern != null) Text(trend.concern, color = look.warn, style = Type.muted.strong())
        }
    }
    val plans = library.plans.filter { it.petId == pet.id && it.open }
    if (pet.present) Card(spacing = 2.dp) {
        CardHead("Next", "Plan") { shell.go(Page.PlanForm(Kind.VET, petId = pet.id)) }
        if (plans.isEmpty()) Muted("Nothing planned.")
        for (plan in plans.take(4)) PlanRow(plan, withPet = false, plain = true)
        if (plans.size > 4) TextButton("All ${plans.size} in the planner") { shell.go(Page.Planner) }
    }
    Facts(pet)
    val vet = library.vet(pet.vetId)
    if (vet != null) Card(spacing = 2.dp) { VetLines(vet) }
    if (pet.habits.isNotBlank()) Card { Heading("Good to know"); Label(pet.habits) }
    if (pet.note.isNotBlank()) Card { Heading("Notes"); Label(pet.note) }
    Papers(pet)
}

@Composable
private fun Facts(pet: Pet) {
    val shell = shell
    val facts = buildList {
        pet.birthday?.let { day ->
            val next = nextAnniversary(day, today)
            val soon = if (pet.present && daysBetween(today, next) in 0..60) "  ·  ${next.away(today)}" else ""
            add("Birthday" to (if (pet.birthdayGuess) "about " else "") + day.text() + soon)
        }
        pet.adopted?.let { add("With you since" to "${it.text()}  ·  ${age(it, pet.died ?: today)}") }
        if (pet.neutered) add("Neutered" to "Yes")
        add("Looks" to pet.looks)
        add("Microchip" to pet.chip)
        add("Tag or registration" to pet.tag)
        add("Pet passport" to pet.passport)
        add("Insurance" to parts(pet.insurer, pet.insuranceNumber))
        add("Blood group" to pet.blood)
        if (pet.weightMin != null || pet.weightMax != null) add("Target weight" to targetText(pet))
    }.filter { it.second.isNotBlank() }
    if (facts.isEmpty()) {
        Card(onClick = { shell.go(Page.PetForm(pet.id)) }) { Heading("Complete ${pet.name}'s page"); Muted("Birthday, microchip, insurance, allergies, target weight: at hand when you need it.") }
        return
    }
    val copied = setOf("Microchip", "Tag or registration", "Pet passport")
    Card(spacing = 2.dp) {
        Heading("Details")
        for ((name, value) in facts) Fact(name, value) {
            if (name in copied) TextButton("Copy") {
                // newer phones say so themselves
                if (!shell.app.phone.copy(name, value)) shell.say("$name copied")
            }
        }
    }
}

@Composable
fun targetText(pet: Pet): String {
    val imperial = settings.imperial
    return when {
        pet.weightMin != null && pet.weightMax != null -> "${weight(pet.weightMin, imperial)} to ${weight(pet.weightMax, imperial)}"
        pet.weightMin != null -> "at least ${weight(pet.weightMin, imperial)}"
        pet.weightMax != null -> "at most ${weight(pet.weightMax, imperial)}"
        else -> ""
    }
}

/** Its passport, pedigree, contract: papers that belong to no entry. */
@Composable
private fun Papers(pet: Pet) {
    val shell = shell
    val papers = library.files(Owner.PET, pet.id)
    val taking = rememberTaking { taken -> shell.run { shell.repo.addPapers(pet.id, taken); shell.say("Added") } }
    Card {
        Heading("Papers")
        if (papers.isEmpty()) Muted("The pet passport, the pedigree, the insurance policy or the contract, as a photo or a PDF.")
        else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            for ((i, paper) in papers.withIndex()) Thumb(paper, 92.dp) { shell.go(Page.Viewer(papers.map { it.file }, i)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Photo", Modifier.weight(1f), enabled = !taking.busy, onClick = taking.camera)
            Button("Picture", Modifier.weight(1f), enabled = !taking.busy, onClick = taking.pictures)
            Button("PDF", Modifier.weight(1f), enabled = !taking.busy, onClick = taking.document)
        }
    }
}

@Composable
private fun WeightTab(pet: Pet) {
    val shell = shell
    val library = library
    val imperial = settings.imperial
    val today = today
    val all = library.weights(pet.id)
    if (all.isEmpty()) return TabPage {
        Empty(Icons.Weight, "Not weighed yet", "Pets hide it well when they are ill. A falling weight is often the first sign.", if (pet.present) "Add a weight" else null) {
            shell.go(Page.EntryForm(Kind.WEIGHT, petId = pet.id))
        }
    }
    var range by rememberSaveable { mutableStateOf(2) }
    val from = listOf(today.minusMonths(3), today.minusYears(1), null)[range]
    val some = all.filter { from == null || it.date >= from }.ifEmpty { all.takeLast(1) }
    val trend = rememberTrend(pet)
    val back = remember(all) { all.reversed() }
    // weighed every day there are thousands of them: only what is seen is made
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Sizes.pad)) {
        item("chart") {
            Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(14.dp)) {
                Card {
                    Segments(listOf("3 months", "1 year", "All"), range) { range = it }
                    val band = if (pet.weightMin != null || pet.weightMax != null) (pet.weightMin ?: pet.weightMax!!)..(pet.weightMax ?: pet.weightMin!!) else null
                    LineChart(some.map { Point(it.date, it.value!!) }, { weight(it, imperial) }, band = band)
                    if (band != null) Muted("The coloured band is the target: ${targetText(pet)}")
                }
                trend?.concern?.let { Notice(it, Icons.Weight) }
                if (pet.present) Button("Add a weight", Modifier.fillMaxWidth(), Icons.Plus, primary = true) { shell.go(Page.EntryForm(Kind.WEIGHT, petId = pet.id)) }
            }
        }
        itemsIndexed(back, { _, entry -> entry.id }, { _, _ -> "weight" }) { i, entry ->
            val change = back.getOrNull(i + 1)?.let { weightChange(entry.value!! - it.value!!, imperial) }
            // together they look like one card
            val top = if (i == 0) Sizes.card else 0.dp
            val bottom = if (i == back.lastIndex) Sizes.card else 0.dp
            Box(Modifier.fillMaxWidth().background(look.surface, RoundedCornerShape(top, top, bottom, bottom)).padding(start = Sizes.pad, end = Sizes.pad, top = top, bottom = bottom)) {
                NavRow(weight(entry.value!!, imperial), parts(entry.date.text(), entry.fact(library), entry.note.lineSequence().firstOrNull()), trailing = { if (change != null) Muted(change) }) { shell.go(Page.OneEntry(entry.id)) }
            }
        }
    }
}

@Composable
private fun HealthTab(pet: Pet) = TabPage {
    val shell = shell
    val library = library
    val today = today
    val entries = library.entriesOf(pet.id)
    val plans = library.plans.filter { it.petId == pet.id && it.open }

    @Composable
    fun Lines(some: List<Entry>, icon: Boolean = false) {
        for (entry in some) NavRow(entry.heading(settings.imperial), parts(entry.date.text(), entry.fact(library)), if (icon) kindIcon(entry.kind) else null) { shell.go(Page.OneEntry(entry.id)) }
    }

    // the latest of each vaccination is the one that counts
    val vaccines = entries.filter { it.kind == Kind.VACCINE }.distinctBy { plain(it.title) }
    Card(spacing = 2.dp) {
        CardHead("Vaccinations", if (pet.present) "Add" else null) { shell.go(Page.EntryForm(Kind.VACCINE, petId = pet.id)) }
        if (vaccines.isEmpty()) Muted("With the day it runs out, so that the phone can remind you in time.")
        for (entry in vaccines) {
            val over = entry.until != null && entry.until < today
            val soon = entry.until != null && !over && entry.until <= today.plusDays(30)
            NavRow(
                entry.heading(), entry.until?.let { if (over) "ran out ${it.away(today)}" else "protects until ${it.text()}" } ?: "given on ${entry.date.text()}",
                if (over) Icons.Alert else Icons.Shield, if (over || soon) look.warn else look.accent, if (over) look.warn else look.muted,
            ) { shell.go(Page.OneEntry(entry.id)) }
        }
    }
    val medicines = plans.filter { it.kind == Kind.MEDICINE }
    val given = entries.filter { it.kind == Kind.MEDICINE }.take(3)
    Card(spacing = 2.dp) {
        CardHead("Medicine", if (pet.present) "Add" else null) { shell.go(Page.PlanForm(Kind.MEDICINE, petId = pet.id)) }
        if (medicines.isEmpty() && given.isEmpty()) Muted("What, how much and when. The phone reminds you, and tells you before the package is empty.")
        for (plan in medicines) PlanRow(plan, withPet = false, plain = true)
        Lines(given)
    }
    Card(spacing = 2.dp) {
        CardHead("Worms, ticks and fleas", if (pet.present) "Add" else null) { shell.go(Page.EntryForm(Kind.PARASITE, petId = pet.id)) }
        val some = entries.filter { it.kind == Kind.PARASITE }.take(3)
        val next = plans.filter { it.kind == Kind.PARASITE }
        if (some.isEmpty() && next.isEmpty()) Muted("When it was given last, and when it is time again.")
        for (plan in next) PlanRow(plan, withPet = false, plain = true)
        Lines(some)
    }
    Card(spacing = 2.dp) {
        CardHead("Symptoms and visits", if (pet.present) "Add" else null) { shell.go(Page.EntryForm(Kind.SYMPTOM, petId = pet.id)) }
        val some = entries.filter { it.kind == Kind.SYMPTOM || it.kind == Kind.VET || it.kind == Kind.HEAT }.take(8)
        if (some.isEmpty()) Muted("What you noticed, and what the vet said.")
        Lines(some, icon = true)
        library.nextHeat(pet, today)?.let { Muted("The next heat is likely around ${it.text()}, going by the last ones.", Modifier.padding(top = 6.dp)) }
    }
    for ((measure, some) in entries.filter { it.kind == Kind.MEASURE && it.value != null }.groupBy { it.measure ?: Measure.OTHER }) {
        for ((title, series) in if (measure == Measure.OTHER) some.groupBy { it.title } else mapOf(measure.label to some)) Card {
            Heading(title.ifBlank { "Measurement" })
            LineChart(series.sortedBy { it.date }.map { Point(it.date, it.value!!) }, { "${number(it, 1)} ${measure.unit}".trim() }, height = 150.dp)
        }
    }
    if (pet.present) Button("Add a measurement", Modifier.fillMaxWidth(), Icons.Thermometer) { shell.go(Page.EntryForm(Kind.MEASURE, petId = pet.id)) }
}

@Composable
private fun FoodTab(pet: Pet) = TabPage {
    val shell = shell
    val library = library
    val today = today
    val diets = library.diets.filter { it.petId == pet.id && library.food(it.foodId) != null }
    val (current, past) = diets.partition { it.active(today) }
    if (diets.isEmpty()) {
        Empty(Icons.Bowl, "What does ${pet.name} eat?", "Write down which food, how much a day, and how it goes down. With the size of the package the app knows when it runs out.", if (pet.present) "Add food" else null) {
            shell.go(Page.FoodForm(petId = pet.id))
        }
        return@TabPage
    }
    Card(spacing = 2.dp) {
        CardHead("Gets now", if (pet.present) "Add" else null) { shell.go(Page.FoodForm(petId = pet.id)) }
        if (current.isEmpty()) Muted("Nothing at the moment.")
        for (diet in current) {
            val food = library.food(diet.foodId)!!
            val stock = library.stockLine(food, today)
            NavRow(
                parts(food.name, food.brand), parts(diet.perDay?.let { "${number(it, 0)} g a day" }, diet.meals, diet.verdict?.label, stock?.first),
                Icons.Bowl, if (stock?.second == true) look.warn else look.accent,
            ) { shell.go(Page.FoodForm(food.id)) }
        }
        library.kcalPerDay(pet.id, today)?.let { Muted("$it kcal a day in all", Modifier.padding(top = 6.dp)) }
    }
    if (past.isNotEmpty()) Card(spacing = 2.dp) {
        Heading("Before")
        for (diet in past) {
            val food = library.food(diet.foodId)!!
            NavRow(parts(food.name, food.brand), parts(diet.perDay?.let { "${number(it, 0)} g a day" }, "${diet.since.text()} to ${diet.until?.text() ?: "today"}", diet.verdict?.label), Icons.History, look.muted) { shell.go(Page.FoodForm(food.id)) }
        }
    }
    val notes = library.entriesOf(pet.id).filter { it.kind == Kind.FOOD }.take(6)
    Card(spacing = 2.dp) {
        CardHead("Appetite and treats", if (pet.present) "Add" else null) { shell.go(Page.EntryForm(Kind.FOOD, petId = pet.id)) }
        if (notes.isEmpty()) Muted("If it eats less than usual, or does not tolerate something.")
        for (entry in notes) NavRow(entry.heading(), parts(entry.date.text(), entry.fact(library))) { shell.go(Page.OneEntry(entry.id)) }
    }
}

@Composable
private fun PicturesTab(pet: Pet) {
    val shell = shell
    val library = library
    val pictures = remember(library, pet.id) {
        val dates = library.entriesOf(pet.id).associate { it.id to it.date }
        library.attachments.filter { it.owner == Owner.ENTRY && it.isImage && it.ownerId in dates }.distinctBy { it.file }.map { it to (it.day ?: dates.getValue(it.ownerId)) }.sortedByDescending { it.second }
    }
    if (pictures.isEmpty()) {
        Empty(Icons.Image, "No pictures yet", "Every picture you add to an entry shows up here too, the newest first. So you can watch ${pet.name} grow up.", if (pet.present) "Add a moment" else null) {
            shell.go(Page.EntryForm(Kind.NOTE, petId = pet.id))
        }
        return
    }
    val names = pictures.map { it.first.file }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        androidx.compose.foundation.lazy.grid.GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(pictures.size, { names[it] }) { i ->
            val (file, day) = pictures[i]
            Box(Modifier.aspectRatio(1f).tap(RoundedCornerShape(10.dp), look.surface2) { shell.go(Page.Viewer(names, i)) }.semantics { contentDescription = "Picture from ${day.text()}" }) {
                Photo(file.file, 320, Modifier.fillMaxSize())
                Text(day.text(), Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(50)).background(look.surface.copy(alpha = 0.9f)).padding(horizontal = 7.dp, vertical = 2.dp), look.text, style = Type.tag)
            }
        }
    }
}
