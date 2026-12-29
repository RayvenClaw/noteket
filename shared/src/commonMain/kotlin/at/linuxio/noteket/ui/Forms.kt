package at.linuxio.noteket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Sex
import at.linuxio.noteket.data.Size
import at.linuxio.noteket.data.Species
import at.linuxio.noteket.logic.WeightUnit
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.minusMonths
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.readNumber

/** A page to fill in. Leaving it with something typed asks first; saving it with something [missing] says what. */
@Composable
fun FormPage(
    title: String, dirty: Boolean, missing: String? = null, save: String = "Save", actions: @Composable RowScope.() -> Unit = {}, onSave: suspend () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shell = shell
    val here = spot
    var saving by remember { mutableStateOf(false) }
    val leave = {
        // while it is saved it closes by itself
        if (saving) Unit
        else if (dirty) shell.question = Question("Discard what you typed?", "It has not been saved yet.", "Discard", "Keep writing", danger = true) { shell.leave(here) } else shell.leave(here)
    }
    BackHandler(dirty || saving) { leave() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { leave() }, actions)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp), Arrangement.spacedBy(14.dp), content = content)
        BottomAction {
            Button(save, Modifier.weight(1f), Icons.Check, primary = true, enabled = !saving) {
                if (missing != null) return@Button shell.say(missing)
                saving = true
                shell.run { try { onSave() } finally { saving = false } }
            }
        }
    }
}

/** The words above a group of chips. */
@Composable
fun Ask(text: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(text, color = look.muted, style = Type.muted.strong())
    content()
}

/** A weight with its unit; what is typed stays as it is until it is saved. */
@Composable
fun WeightField(label: String, text: String, unit: WeightUnit, modifier: Modifier = Modifier, now: Boolean = false, placeholder: String = "", onText: (String) -> Unit, onUnit: (WeightUnit) -> Unit) = Field(
    text, onText, label, modifier, placeholder = placeholder, typed = Typed.NUMBER, now = now, error = if (text.isNotBlank() && readNumber(text) == null) "Not a number" else null,
    trailing = {
        Row(Modifier.padding(4.dp)) {
            for (u in WeightUnit.of(settings.imperial)) Box(
                Modifier.size(46.dp, 40.dp).tap(Shapes.small, eased(if (u == unit) look.accentSoft else look.accentSoft.copy(alpha = 0f))) { onUnit(u) }.semantics { selected = u == unit; contentDescription = u.label }, Alignment.Center,
            ) { Text(u.label, color = if (u == unit) look.accentText else look.muted, style = Type.tab.strong()) }
        }
    },
)

fun grams(text: String, unit: WeightUnit): Double? = readNumber(text)?.takeIf { it > 0 }?.let { it * unit.grams }

/** The same, but what was shown and not changed stays exactly [was]: what a field shows is rounded, above all in pounds. */
fun grams(text: String, unit: WeightUnit, was: Double?): Double? = if (was != null && text == weightText(was, unit)) was else grams(text, unit)

fun weightText(grams: Double?, unit: WeightUnit) = grams?.let { number(it / unit.grams, if (unit == WeightUnit.GRAM) 1 else 3) }.orEmpty()

@Composable
fun HuePicker(hue: Int, onPick: (Int) -> Unit) = Chips {
    val dark = look.dark
    for ((i, name) in Look.HUES.withIndex()) {
        val own = Look(dark, i)
        Box(
            Modifier.size(44.dp).tap(CircleShape) { onPick(i) }.then(if (i == hue) Modifier.border(2.dp, own.accent, CircleShape) else Modifier).semantics { contentDescription = name; selected = i == hue }, Alignment.Center,
        ) {
            Box(Modifier.size(32.dp).background(own.accent, CircleShape), Alignment.Center) { if (i == hue) Pic(Icons.Check, own.onAccent, 18.dp) }
        }
    }
}

@Composable
fun PetForm(id: Long) {
    val shell = shell
    val here = spot
    val library = library
    val today = today
    val old = library.pet(id)
    if (id != 0L && old == null) return
    // each new pet gets a colour nobody has yet
    val initial = remember { old ?: Pet(hue = Look.HUES.indices.firstOrNull { hue -> library.pets.none { it.hue == hue } } ?: 0) }
    var pet by rememberDraft { initial }
    var more by rememberSaveable { mutableStateOf(id != 0L) }
    var unit by rememberSaveable { mutableStateOf(WeightUnit.fitting(initial.weightMax ?: initial.weightMin ?: if (initial.species.small) 100.0 else 4000.0, shell.app.store.settings.value.imperial)) }
    var min by rememberSaveable { mutableStateOf(weightText(initial.weightMin, unit)) }
    var max by rememberSaveable { mutableStateOf(weightText(initial.weightMax, unit)) }
    val weightsChanged = min != weightText(initial.weightMin, unit) || max != weightText(initial.weightMax, unit)
    val wrong = listOf(min, max).any { it.isNotBlank() && grams(it, unit) == null } || (grams(min, unit) ?: 0.0) > (grams(max, unit) ?: Double.MAX_VALUE)
    var byAge by rememberSaveable { mutableStateOf(false) }
    var years by rememberSaveable { mutableStateOf("") }
    var months by rememberSaveable { mutableStateOf("") }
    // which picture lies under the frame
    var cutting by rememberSaveable { mutableStateOf<String?>(null) }
    val taking = rememberTaking(many = false) { taken -> cutting = taken.first().file }
    CropDialog(cutting, { cutting = null }) { cutting = null; pet = pet.copy(photo = it.file) }

    FormPage(
        if (old == null) "New pet" else "Edit ${old.name}", pet != initial || weightsChanged, if (pet.name.isBlank()) "Give it a name first." else if (wrong) "Look at the target weight again." else null,
        actions = {
            if (old != null) IconButton(Icons.Trash, "Delete ${old.name}") {
                val entries = library.entriesOf(id).size
                shell.question = Question("Delete ${old.name}?", "With ${count(entries, "entry", "entries")}, all pictures and plans. If ${old.name} died or moved away, you can say so on this page instead, and keep everything.", "Delete", danger = true) {
                    shell.act("${old.name} deleted") { shell.repo.removePet(id).also { shell.nav.choose(Page.Pets) } }
                }
            }
        },
        onSave = {
            val saved = shell.repo.save(pet.copy(name = pet.name.trim(), weightMin = grams(min, unit, initial.weightMin), weightMax = grams(max, unit, initial.weightMax)))
            if (id != 0L) shell.leave(here) else if (shell.nav.top.key == here.key) shell.nav.swap(Page.OnePet(saved))
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(if (pet.photo != null) Modifier.tap(Shapes.tile) { cutting = pet.photo }.semantics { contentDescription = "Move the picture" } else Modifier) { Avatar(pet, 96.dp) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Button(if (taking.busy) "…" else if (pet.photo == null) "Choose a picture" else "Another picture", Modifier.fillMaxWidth(), Icons.Image, enabled = !taking.busy, onClick = taking.pictures)
                Button("Take a photo", Modifier.fillMaxWidth(), Icons.Camera, enabled = !taking.busy, onClick = taking.camera)
            }
        }
        Field(pet.name, { pet = pet.copy(name = it) }, "Name", typed = Typed.NAME)
        Ask("What is it?") {
            Chips { for (species in Species.entries) Chip(species.label, pet.species == species, if (species == Species.OTHER) null else speciesIcon(species)) { pet = pet.copy(species = species) } }
        }
        if (pet.species == Species.OTHER) Field(pet.speciesName, { pet = pet.copy(speciesName = it) }, "Which animal", placeholder = "Alpaca")
        Field(pet.breed, { pet = pet.copy(breed = it) }, "Breed", typed = Typed.NAME)
        Segments(listOf("Female", "Male", "Not known"), when (pet.sex) { Sex.FEMALE -> 0; Sex.MALE -> 1; Sex.UNKNOWN -> 2 }) { pet = pet.copy(sex = listOf(Sex.FEMALE, Sex.MALE, Sex.UNKNOWN)[it]) }
        Toggle("Neutered", pet.neutered) { pet = pet.copy(neutered = it) }
        DayField("Birthday", pet.birthday, clearable = true, to = today) { pet = pet.copy(birthday = it); byAge = false }
        if (pet.birthday == null && !byAge) TextButton("I only know how old it is") { byAge = true }
        if (byAge) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            fun change(y: String, m: String) {
                years = y.filter(Char::isDigit).take(3)
                months = m.filter(Char::isDigit).take(2)
                // older than any pet: a finger that slipped
                val sum = ((years.toLongOrNull() ?: 0) * 12 + (months.toLongOrNull() ?: 0)).coerceAtMost(200 * 12)
                pet = if (years.isEmpty() && months.isEmpty()) pet.copy(birthday = null, birthdayGuess = false) else pet.copy(birthday = today.minusMonths(sum), birthdayGuess = true)
            }
            Field(years, { change(it, months) }, "Years", Modifier.weight(1f), typed = Typed.NUMBER, now = true)
            Field(months, { change(years, it) }, "Months", Modifier.weight(1f), typed = Typed.NUMBER)
        }
        if (pet.birthday != null) Toggle("Only a guess", pet.birthdayGuess, hint = "The age is then shown as “about”.") { pet = pet.copy(birthdayGuess = it) }
        if (pet.species == Species.DOG) Ask("Full-grown it weighs") {
            Chips { for (size in Size.entries) Chip(size.label, pet.size == size) { pet = pet.copy(size = if (pet.size == size) null else size) } }
        }
        Ask("Colour") { HuePicker(pet.hue) { pet = pet.copy(hue = it) } }
        if (!more) {
            Button("More details", Modifier.fillMaxWidth(), Icons.Down) { more = true }
            return@FormPage
        }
        DayField("With you since", pet.adopted, clearable = true, to = today) { pet = pet.copy(adopted = it) }
        Field(pet.looks, { pet = pet.copy(looks = it) }, "Looks", placeholder = "Black with a white paw")
        Heading("Health")
        Field(pet.allergies, { pet = pet.copy(allergies = it) }, "Allergies and what it must not have", lines = 2)
        Field(pet.conditions, { pet = pet.copy(conditions = it) }, "Lasting conditions", lines = 2, placeholder = "Heart murmur, arthritis")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WeightField("Should weigh from", min, unit, Modifier.weight(1f), onText = { min = it }) { unit = it }
            Field(max, { max = it }, "to (${unit.label})", Modifier.weight(0.7f), typed = Typed.NUMBER, error = if (max.isNotBlank() && grams(max, unit) == null) "Not a number" else null)
        }
        if (wrong && grams(min, unit) != null && grams(max, unit) != null) Muted("The first weight must be the smaller one.", color = look.danger)
        Field(pet.blood, { pet = pet.copy(blood = it) }, "Blood group", typed = Typed.CODE)
        Heading("Papers and numbers")
        Field(pet.chip, { pet = pet.copy(chip = it) }, "Microchip number", typed = Typed.CODE, placeholder = "15 digits")
        Field(pet.tag, { pet = pet.copy(tag = it) }, "Tag or registration", typed = Typed.CODE)
        Field(pet.passport, { pet = pet.copy(passport = it) }, "Pet passport", typed = Typed.CODE)
        Field(pet.insurer, { pet = pet.copy(insurer = it) }, "Insurance", typed = Typed.NAME)
        Field(pet.insuranceNumber, { pet = pet.copy(insuranceNumber = it) }, "Policy number", typed = Typed.CODE)
        VetPicker("Its vet", pet.vetId) { pet = pet.copy(vetId = it) }
        Heading("In words")
        Field(pet.habits, { pet = pet.copy(habits = it) }, "Good to know for a sitter", lines = 3, placeholder = "Afraid of thunder. The lead hangs behind the door.")
        Field(pet.note, { pet = pet.copy(note = it) }, "Notes", lines = 3)
        if (old != null) {
            Heading("Not here any more")
            Toggle("Lives somewhere else now", pet.away, hint = "No reminders any more, everything else stays.") { pet = pet.copy(away = it) }
            DayField("Died on", pet.died, clearable = true, from = pet.birthday, to = today) { pet = pet.copy(died = it) }
        }
    }
}
