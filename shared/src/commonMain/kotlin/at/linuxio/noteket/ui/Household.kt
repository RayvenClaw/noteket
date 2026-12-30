package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Diet
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.FoodType
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Verdict
import at.linuxio.noteket.data.Vet
import at.linuxio.noteket.logic.active
import at.linuxio.noteket.logic.costs
import at.linuxio.noteket.logic.full
import at.linuxio.noteket.logic.left
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.money
import at.linuxio.noteket.logic.moneyShort
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.pace
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.perDay
import at.linuxio.noteket.logic.plusMonths
import at.linuxio.noteket.logic.readNumber
import at.linuxio.noteket.logic.refill
import at.linuxio.noteket.logic.short
import at.linuxio.noteket.logic.stockLine
import kotlinx.datetime.LocalDate

/** A page below another one: a title and one column. */
@Composable
fun SubPage(title: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shell = shell
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.back() }, actions)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp), Arrangement.spacedBy(12.dp), content = content)
    }
}

// ---- food ----

@Composable
fun FoodsPage() = SubPage("Food cupboard", { val shell = shell; IconButton(Icons.Plus, "Add food") { shell.go(Page.FoodForm()) } }) {
    val shell = shell
    val library = library
    val today = today
    if (library.foods.isEmpty()) {
        Empty(Icons.Box, "The cupboard is empty", "Add a food with the size of its package and how much each pet gets. The app works out how long it will do, and tells you before it runs out.", "Add food") { shell.go(Page.FoodForm()) }
        return@SubPage
    }
    val (used, old) = library.foods.partition { food -> library.perDay(food, today) > 0 || library.diets.any { it.foodId == food.id && it.active(today) } }
    for ((title, foods) in listOf("" to used, "Not eaten at the moment" to old)) {
        if (foods.isEmpty()) continue
        if (title.isNotEmpty()) CardTitle(title)
        for (food in foods) Card(spacing = 6.dp, onClick = { shell.go(Page.FoodForm(food.id)) }) {
            val stock = remember(library, food, today) { library.stockLine(food, today) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(Owner.FOOD, food.id, 52.dp) { IconTile(Icons.Bowl, 52.dp) }
                Column(Modifier.weight(1f)) {
                    Text(food.name, color = look.text, style = Type.row)
                    Text(parts(food.brand, food.type.label), color = look.muted, style = Type.small)
                }
            }
            val eaters = library.diets.filter { it.foodId == food.id && it.active(today) }
            if (eaters.isNotEmpty()) Muted(eaters.mapNotNull { diet -> library.pet(diet.petId)?.let { pet -> pet.name + (diet.perDay?.let { " ${number(it, 1)} g a day" } ?: "") } }.joinToString())
            if (stock != null) Text(stock.first, color = if (stock.second) look.warn else look.text, style = Type.muted.strong())
            if (food.pack != null && title.isEmpty()) Button("New package", Modifier.fillMaxWidth().padding(top = 4.dp), Icons.Plus) {
                shell.act("Package added") {
                    val diets = library.diets.filter { it.foodId == food.id && it.active(today) }
                    shell.repo.save(library.refill(food, food.pack, today), diets, today)
                    suspend { shell.repo.save(food, diets, today) }
                }
            }
        }
    }
}

/** As many digits as can be typed: what a field shows is saved again, and must not become another number by that. */
private fun exact(value: Double) = number(value, 4)

@Composable
fun FoodForm(id: Long, petId: Long) {
    val shell = shell
    val here = spot
    val library = library
    val today = today
    val old = library.food(id)
    if (id != 0L && old == null) return
    val initial = remember { old ?: Food() }
    val had = remember { if (old == null) (if (petId != 0L) listOf(Diet(petId = petId, since = today)) else emptyList()) else library.diets.filter { it.foodId == id && it.active(today) } }
    var food by rememberDraft { initial }
    val pictures = remember { if (old == null) emptyList() else library.files(Owner.FOOD, old.id) }
    var files by rememberDraft { pictures }
    TakeShared { files = files + it }
    var diets by rememberDraft { had }
    var kcal by rememberSaveable { mutableStateOf(initial.kcal?.let(::exact).orEmpty()) }
    var pack by rememberSaveable { mutableStateOf(initial.pack?.let(::exact).orEmpty()) }
    val startLeft = remember { old?.let { library.left(it, today) }?.let { number(it, 0) }.orEmpty() }
    var left by rememberSaveable { mutableStateOf(startLeft) }
    var amounts by rememberDraft { had.associate { it.petId to it.perDay?.let(::exact).orEmpty() } }
    fun wrong(text: String) = text.isNotBlank() && readNumber(text) == null
    val missing = if (food.name.isBlank()) "Give it a name first." else if (listOf(kcal, pack, left).any(::wrong) || diets.any { wrong(amounts[it.petId].orEmpty()) }) "One of the numbers is not a number." else null
    val now = Triple(food, diets, listOf(kcal, pack, left))
    val before = remember { Triple(initial, had, listOf(initial.kcal?.let(::exact).orEmpty(), initial.pack?.let(::exact).orEmpty(), startLeft)) }

    FormPage(
        if (old == null) "New food" else "Edit food", now != before || files != pictures || diets.any { amounts[it.petId].orEmpty() != it.perDay?.let(::exact).orEmpty() }, missing,
        actions = {
            if (old != null) IconButton(Icons.Trash, "Delete ${old.name}") {
                shell.back()
                shell.act("${old.name} deleted") { shell.repo.removeFood(id) }
            }
        },
        onSave = {
            // only what was typed anew starts a new count
            val counted = left != startLeft
            shell.repo.save(
                food.copy(
                    name = food.name.trim(), kcal = readNumber(kcal), pack = readNumber(pack)?.takeIf { it > 0 },
                    stock = if (counted) readNumber(left) else food.stock, stockDay = if (counted) today.takeIf { left.isNotBlank() } else food.stockDay,
                ),
                diets.map { it.copy(perDay = readNumber(amounts[it.petId].orEmpty())?.takeIf { g -> g > 0 }) }, today, files,
            )
            shell.leave(here)
            shell.say("Saved")
        },
    ) {
        Field(food.name, { food = food.copy(name = it) }, "Name", placeholder = "Chicken and rice")
        Field(food.brand, { food = food.copy(brand = it) }, "Brand", typed = Typed.NAME)
        Ask("What kind?") { Chips { for (type in FoodType.entries) Chip(type.label, food.type == type) { food = food.copy(type = type) } } }
        AttachmentsField(files) { files = it }
        Heading("Who gets it?")
        for (pet in library.pets.filter { it.present || diets.any { d -> d.petId == it.id } }) {
            val diet = diets.firstOrNull { it.petId == pet.id }
            Card {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Avatar(pet, 36.dp)
                    Toggle(pet.name, diet != null, Modifier.weight(1f)) { on -> diets = if (on) diets + (had.firstOrNull { it.petId == pet.id } ?: Diet(petId = pet.id, since = today)) else diets.filter { it.petId != pet.id } }
                }
                if (diet != null) {
                    fun change(new: Diet) { diets = diets.map { if (it.petId == pet.id) new else it } }
                    Field(amounts[pet.id].orEmpty(), { amounts = amounts + (pet.id to it) }, "Grams a day", typed = Typed.NUMBER, error = if (wrong(amounts[pet.id].orEmpty())) "Not a number" else null)
                    Field(diet.meals, { change(diet.copy(meals = it)) }, "When and how", placeholder = "Half at 7:00, half at 18:00")
                    Chips { for (verdict in Verdict.entries) Chip(verdict.label, diet.verdict == verdict) { change(diet.copy(verdict = if (diet.verdict == verdict) null else verdict)) } }
                }
            }
        }
        Heading("Package")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(pack, { pack = it }, "Grams in a package", Modifier.weight(1f), typed = Typed.NUMBER, error = if (wrong(pack)) "Not a number" else null)
            Field(left, { left = it }, "Grams there now", Modifier.weight(1f), typed = Typed.NUMBER, error = if (wrong(left)) "Not a number" else null)
        }
        if (readNumber(pack) != null && left.isBlank()) TextButton("One full package is there") { left = pack }
        Ask("Tell me before it runs out") { Chips { for (days in listOf(null, 3, 5, 7, 14)) Chip(if (days == null) "No" else "$days days", food.warn == days) { food = food.copy(warn = days) } } }
        Field(kcal, { kcal = it }, "Kilocalories in 100 g", typed = Typed.NUMBER, error = if (wrong(kcal)) "Not a number" else null)
        Field(food.note, { food = food.copy(note = it) }, "Notes", lines = 2, placeholder = "Where to buy it, what is in it")
    }
}

// ---- whom to call ----

@Composable
fun VetsPage() = SubPage("Vets and contacts", { val shell = shell; IconButton(Icons.Plus, "Add a contact") { shell.go(Page.VetForm()) } }) {
    val shell = shell
    val vets = library.vets.sortedByDescending { it.emergency }
    if (vets.isEmpty()) {
        Empty(Icons.Call, "Whom do you call?", "Your vet, the clinic that is open at night, the groomer, the sitter. One tap calls them.", "Add a contact") { shell.go(Page.VetForm()) }
        return@SubPage
    }
    for (vet in vets) Card(spacing = 2.dp) { VetLines(vet) }
}

/** Name, and what one can do: call, write, find the way. Other apps do that, this one cannot. */
@Composable
fun VetLines(vet: Vet) {
    val shell = shell
    NavRow(vet.name, parts(vet.role, if (vet.emergency) "for emergencies" else null, vet.hours), leading = {
        Cover(Owner.VET, vet.id) { IconTile(if (vet.emergency) Icons.Alert else Icons.Stethoscope, tint = if (vet.emergency) look.danger else look.accent) }
    }) { shell.go(Page.VetForm(vet.id)) }
    if (vet.note.isNotBlank()) Muted(vet.note, Modifier.padding(bottom = 6.dp))
    if (vet.phone.isNotBlank() || vet.address.isNotBlank() || vet.email.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vet.phone.isNotBlank()) Button("Call", Modifier.weight(1f), Icons.Call) { shell.open("This phone cannot call.") { call(vet.phone) } }
        if (vet.address.isNotBlank()) Button("Map", Modifier.weight(1f), Icons.Place) { shell.open("There is no map app on this phone.") { map(vet.address) } }
        if (vet.email.isNotBlank()) Button("Mail", Modifier.weight(1f), Icons.Mail) { shell.open("There is no mail app on this phone.") { mail(vet.email) } }
    }
}

@Composable
fun VetForm(id: Long) {
    val shell = shell
    val here = spot
    val library = library
    val old = library.vet(id)
    if (id != 0L && old == null) return
    val initial = remember { old ?: Vet(role = if (library.vets.isEmpty()) "Vet" else "") }
    var vet by rememberDraft { initial }
    val had = remember { if (old == null) emptyList() else library.files(Owner.VET, old.id) }
    var files by rememberDraft { had }
    FormPage(
        if (old == null) "New contact" else "Edit contact", vet != initial || files != had, if (vet.name.isBlank()) "Give it a name first." else null,
        actions = {
            if (old != null) IconButton(Icons.Trash, "Delete ${old.name}") {
                shell.back()
                shell.act("${old.name} deleted") { shell.repo.removeVet(id) }
            }
        },
        onSave = {
            val saved = shell.repo.save(vet.copy(name = vet.name.trim()), files)
            if (id == 0L) shell.newVet = saved
            shell.leave(here)
            shell.say("Saved")
        },
    ) {
        Field(vet.name, { vet = vet.copy(name = it) }, "Name", typed = Typed.NAME, placeholder = "Dr. Huber")
        Field(vet.role, { vet = vet.copy(role = it) }, "What they do")
        Chips { for (role in listOf("Vet", "Clinic", "Groomer", "Sitter", "Trainer", "Breeder", "Insurance")) Chip(role, vet.role == role) { vet = vet.copy(role = role) } }
        Field(vet.phone, { vet = vet.copy(phone = it) }, "Phone", typed = Typed.PHONE)
        Toggle("For emergencies", vet.emergency, hint = "Answers at night and at the weekend; stands on top of the list.") { vet = vet.copy(emergency = it) }
        Field(vet.email, { vet = vet.copy(email = it) }, "E-mail", typed = Typed.EMAIL)
        Field(vet.address, { vet = vet.copy(address = it) }, "Address", lines = 2, typed = Typed.NAME)
        Field(vet.hours, { vet = vet.copy(hours = it) }, "Opening hours", lines = 2, placeholder = "Mon to Fri 8 to 12, 15 to 18")
        Field(vet.note, { vet = vet.copy(note = it) }, "Notes", lines = 2)
        AttachmentsField(files) { files = it }
    }
}

@Composable
fun VetPicker(label: String, vetId: Long?, onChange: (Long?) -> Unit) {
    val shell = shell
    val vets = library.vets
    // the one that was made from here is the one that was meant
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shell.newVet, asked) {
        val made = shell.newVet ?: return@LaunchedEffect
        if (asked) onChange(made)
        asked = false
        shell.newVet = null
    }
    Ask(label) {
        Chips {
            for (vet in vets) Chip(vet.name, vet.id == vetId) { onChange(if (vet.id == vetId) null else vet.id) }
            Chip("New contact", icon = Icons.Plus) { asked = true; shell.newVet = null; shell.go(Page.VetForm()) }
        }
    }
}

// ---- money ----

@Composable
fun CostsPage() = SubPage("Expenses") {
    val library = library
    val settings = settings
    val today = today
    val years = remember(library.entries, today.year) { (library.entries.filter { it.cost != null }.map { it.date.year } + today.year).distinct().sortedDescending() }
    var year by rememberSaveable { mutableStateOf(years.first()) }
    var pet by rememberSaveable { mutableStateOf(0L) }
    var month by rememberSaveable { mutableStateOf<Int?>(null) }
    val some = remember(library.entries, pet) { library.entries.filter { pet == 0L || it.petId == pet } }
    val all = remember(some, year) { costs(some, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)) }
    val part = month?.let { m -> remember(some, year, m) { LocalDate.of(year, m + 1, 1).let { costs(some, it, it.plusMonths(1).minusDays(1)) } } } ?: all
    val pace = remember(some, year, today) { pace(some, year, today) }
    fun name(m: Int) = LocalDate.of(year, m + 1, 1).month.full
    if (years.size > 1) Chips { for (y in years) Chip("$y", y == year) { year = y; month = null } }
    if (library.pets.size > 1) Chips {
        Chip("All", pet == 0L) { pet = 0 }
        for (one in library.pets) Chip(one.name, pet == one.id, leading = { Avatar(one, 26.dp) }) { pet = if (pet == one.id) 0 else one.id }
    }
    if (all.total == 0L) {
        Empty(Icons.Wallet, "No expenses in $year", "Add what it cost to a visit, a vaccination or a purchase, and the sums appear here.")
        return@SubPage
    }
    Card {
        Text(money(part.total, settings.currency), color = look.text, style = Type.figure)
        Muted(month?.let { "in ${name(it)} $year" } ?: "in $year, tap a month to see it alone")
        if (month == null) {
            pace.monthly?.let { Muted("About ${moneyShort(it, settings.currency)} a month") }
            pace.before?.let { Muted("${if (year == today.year) "By this day in ${year - 1}" else "In ${year - 1}"} it was ${money(it, settings.currency)}") }
        }
        BarChart(all.months.map { (m, sum) -> m.month.short to sum.toDouble() }, { moneyShort(it.toLong(), settings.currency) }, picked = month) { month = it }
    }
    if (part.kinds.isNotEmpty()) Card(spacing = 2.dp, title = "What for") {
        for ((kind, sum) in part.kinds) CountRow(kind.label, money(sum, settings.currency), sum.toFloat() / part.total) { IconTile(kindIcon(kind), 36.dp) }
    }
    if (part.pets.size > 1) Card(spacing = 2.dp, title = "For whom") {
        for ((id, sum) in part.pets) library.pet(id)?.let { one -> CountRow(one.name, money(sum, settings.currency), sum.toFloat() / part.total) { Avatar(one, 36.dp) } }
    }
}
