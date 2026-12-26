package at.linuxio.noteket.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import at.linuxio.noteket.data.Diet
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.FoodType
import at.linuxio.noteket.data.Verdict
import at.linuxio.noteket.data.Vet
import at.linuxio.noteket.logic.active
import at.linuxio.noteket.logic.costs
import at.linuxio.noteket.logic.left
import at.linuxio.noteket.logic.money
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.perDay
import at.linuxio.noteket.logic.readNumber
import at.linuxio.noteket.logic.refill
import at.linuxio.noteket.logic.stockLine
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A page below another one: a title and one column. */
@Composable
fun SubPage(title: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shell = shell
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.back() }, actions)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Sizes.pad), Arrangement.spacedBy(14.dp), content = content)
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
        if (title.isNotEmpty()) Text(title, color = look.muted, style = Type.muted.strong())
        for (food in foods) Card(spacing = 6.dp, onClick = { shell.go(Page.FoodForm(food.id)) }) {
            val stock = library.stockLine(food, today)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(Icons.Bowl)
                Column(Modifier.weight(1f)) {
                    Text(food.name, color = look.text, style = Type.item)
                    Text(parts(food.brand, food.type.label), color = look.muted, style = Type.small)
                }
            }
            val eaters = library.diets.filter { it.foodId == food.id && it.active(today) }
            if (eaters.isNotEmpty()) Muted(eaters.mapNotNull { diet -> library.pet(diet.petId)?.let { pet -> pet.name + (diet.perDay?.let { " ${number(it, 0)} g a day" } ?: "") } }.joinToString())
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
    var diets by rememberDraft { had }
    var kcal by rememberSaveable { mutableStateOf(initial.kcal?.let { number(it, 1) }.orEmpty()) }
    var pack by rememberSaveable { mutableStateOf(initial.pack?.let { number(it, 0) }.orEmpty()) }
    val startLeft = remember { old?.let { library.left(it, today) }?.let { number(it, 0) }.orEmpty() }
    var left by rememberSaveable { mutableStateOf(startLeft) }
    var amounts by rememberDraft { had.associate { it.petId to it.perDay?.let { g -> number(g, 1) }.orEmpty() } }
    fun wrong(text: String) = text.isNotBlank() && readNumber(text) == null
    val missing = if (food.name.isBlank()) "Give it a name first." else if (listOf(kcal, pack, left).any(::wrong) || diets.any { wrong(amounts[it.petId].orEmpty()) }) "One of the numbers is not a number." else null
    val now = Triple(food, diets, listOf(kcal, pack, left))
    val before = remember { Triple(initial, had, listOf(initial.kcal?.let { number(it, 1) }.orEmpty(), initial.pack?.let { number(it, 0) }.orEmpty(), startLeft)) }

    FormPage(
        if (old == null) "New food" else "Edit food", now != before || diets.any { amounts[it.petId].orEmpty() != it.perDay?.let { g -> number(g, 1) }.orEmpty() }, missing,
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
                diets.map { it.copy(perDay = readNumber(amounts[it.petId].orEmpty())?.takeIf { g -> g > 0 }) }, today,
            )
            shell.leave(here)
            shell.say("Saved")
        },
    ) {
        Field(food.name, { food = food.copy(name = it) }, "Name", placeholder = "Chicken and rice")
        Field(food.brand, { food = food.copy(brand = it) }, "Brand", typed = Typed.NAME)
        Ask("What kind?") { Chips { for (type in FoodType.entries) Chip(type.label, food.type == type) { food = food.copy(type = type) } } }
        Heading("Who gets it?")
        for (pet in library.pets.filter { it.present || diets.any { d -> d.petId == it.id } }) {
            val diet = diets.firstOrNull { it.petId == pet.id }
            Card {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Avatar(pet, 36.dp)
                    Toggle(pet.name, diet != null, Modifier.weight(1f)) { on -> diets = if (on) diets + Diet(petId = pet.id, since = today) else diets.filter { it.petId != pet.id } }
                }
                if (diet != null) {
                    fun change(new: Diet) { diets = diets.map { if (it.petId == pet.id) new else it } }
                    Field(amounts[pet.id].orEmpty(), { amounts = amounts + (pet.id to it) }, "Grams a day", typed = Typed.NUMBER, ground = look.surface, error = if (wrong(amounts[pet.id].orEmpty())) "Not a number" else null)
                    Field(diet.meals, { change(diet.copy(meals = it)) }, "When and how", placeholder = "Half at 7:00, half at 18:00", ground = look.surface)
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
    NavRow(vet.name, parts(vet.role, if (vet.emergency) "for emergencies" else null, vet.hours), if (vet.emergency) Icons.Alert else Icons.Stethoscope, if (vet.emergency) look.danger else look.accent) { shell.go(Page.VetForm(vet.id)) }
    if (vet.note.isNotBlank()) Muted(vet.note, Modifier.padding(bottom = 6.dp))
    if (vet.phone.isNotBlank() || vet.address.isNotBlank() || vet.email.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vet.phone.isNotBlank()) Button("Call", Modifier.weight(1f), Icons.Call) { shell.open(Intent(Intent.ACTION_DIAL, "tel:${android.net.Uri.encode(vet.phone)}".toUri()), "This phone cannot call.") }
        if (vet.address.isNotBlank()) Button("Map", Modifier.weight(1f), Icons.Place) { shell.open(Intent(Intent.ACTION_VIEW, "geo:0,0?q=${android.net.Uri.encode(vet.address)}".toUri()), "There is no map app on this phone.") }
        if (vet.email.isNotBlank()) Button("Mail", Modifier.weight(1f), Icons.Mail) { shell.open(Intent(Intent.ACTION_SENDTO, "mailto:${android.net.Uri.encode(vet.email)}".toUri()), "There is no mail app on this phone.") }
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
    FormPage(
        if (old == null) "New contact" else "Edit contact", vet != initial, if (vet.name.isBlank()) "Give it a name first." else null,
        actions = {
            if (old != null) IconButton(Icons.Trash, "Delete ${old.name}") {
                shell.back()
                shell.act("${old.name} deleted") { shell.repo.removeVet(id) }
            }
        },
        onSave = {
            val saved = shell.repo.save(vet.copy(name = vet.name.trim()))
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
    val years = remember(library) { (library.entries.filter { it.cost != null }.map { it.date.year } + today.year).distinct().sortedDescending() }
    var year by rememberSaveable { mutableStateOf(years.first()) }
    var pet by rememberSaveable { mutableStateOf(0L) }
    var month by rememberSaveable { mutableStateOf<Int?>(null) }
    val some = remember(library, pet) { library.entries.filter { pet == 0L || it.petId == pet } }
    val all = remember(some, year) { costs(some, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)) }
    val part = month?.let { m -> remember(some, year, m) { LocalDate.of(year, m + 1, 1).let { costs(some, it, it.plusMonths(1).minusDays(1)) } } } ?: all
    fun name(m: Int) = LocalDate.of(year, m + 1, 1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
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
        BarChart(all.months.map { (m, sum) -> m.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) to sum.toDouble() }, { whole(it.toLong(), settings.currency) }, picked = month) { month = it }
    }
    if (part.kinds.isNotEmpty()) Card(spacing = 2.dp) {
        Heading("What for")
        for ((kind, sum) in part.kinds) SumRow(sum, part.total, kind.label) { Pic(kindIcon(kind), look.accent) }
    }
    if (part.pets.size > 1) Card(spacing = 2.dp) {
        Heading("For whom")
        for ((id, sum) in part.pets) library.pet(id)?.let { one -> SumRow(sum, part.total, one.name) { Avatar(one, 28.dp) } }
    }
}

@Composable
private fun SumRow(sum: Long, total: Long, name: String, leading: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    leading()
    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
        Row {
            Label(name, Modifier.weight(1f))
            Label(money(sum, settings.currency))
        }
        Box(Modifier.fillMaxWidth()) { Bar(sum.toFloat() / total) }
    }
}

/** For an axis: without cents. */
private fun whole(cents: Long, currency: String) = money(cents, currency).replace(Regex("[.,]0+(?=\\D)"), "")
