package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.Species
import at.linuxio.noteket.logic.atTime
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.fact
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.money
import at.linuxio.noteket.logic.name
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.needsForm
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.rhythm

fun kindIcon(kind: Kind): ImageVector = when (kind) {
    Kind.WEIGHT -> Icons.Weight
    Kind.VET -> Icons.Stethoscope
    Kind.VACCINE -> Icons.Syringe
    Kind.PARASITE -> Icons.Bug
    Kind.MEDICINE -> Icons.Pill
    Kind.SYMPTOM -> Icons.Pulse
    Kind.MEASURE -> Icons.Thermometer
    Kind.FOOD -> Icons.Bowl
    Kind.CARE -> Icons.Scissors
    Kind.HEAT -> Icons.Droplet
    Kind.PURCHASE -> Icons.Bag
    Kind.NOTE -> Icons.Sparkles
}

fun speciesIcon(species: Species): ImageVector = when (species) {
    Species.DOG -> Icons.Dog
    Species.CAT -> Icons.Cat
    Species.RABBIT -> Icons.Rabbit
    Species.HAMSTER, Species.GUINEA_PIG, Species.RAT -> Icons.Rat
    Species.FERRET -> Icons.Squirrel
    Species.BIRD, Species.CHICKEN -> Icons.Bird
    Species.FISH -> Icons.Fish
    Species.TURTLE -> Icons.Turtle
    else -> Icons.Paw
}

/** One entry: its picture or what it is about, then its name and what matters, as calm text. */
@Composable
fun EntryRow(entry: Entry, modifier: Modifier = Modifier, withPet: Boolean = true, onClick: () -> Unit) {
    val library = library
    val files = library.files(Owner.ENTRY, entry.id)
    val pet = library.pet(entry.petId)
    if (settings.compact) return Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).tap(RoundedCornerShape(Sizes.card), look.surface, onTap = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Hued(pet?.hue ?: 0) { Badge(kindIcon(entry.kind), 32.dp) }
        Column(Modifier.weight(1f)) {
            Text(entry.heading(settings.imperial), color = look.text, style = Type.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                parts(entry.date.near(today), pet?.name?.takeIf { withPet && library.pets.size > 1 }, if (files.isEmpty()) null else pictures(files.size)),
                color = look.muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.cost != null) Text(money(entry.cost, settings.currency), color = look.muted, style = Type.small)
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 76.dp).tap(RoundedCornerShape(Sizes.card), look.surface, onTap = onClick).padding(10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp), Alignment.Center) {
            if (files.isEmpty()) Hued(pet?.hue ?: 0) { Badge(kindIcon(entry.kind), 44.dp) }
            else {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) { Photo(files.first().file, 320, Modifier.size(56.dp)) }
                if (files.size > 1) Box(Modifier.align(Alignment.BottomEnd).padding(3.dp)) { Tag("${files.size}", look.surface, look.text) }
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            val heading = entry.heading(settings.imperial)
            Text(heading, color = look.text, style = Type.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val fact = parts(entry.fact(library), entry.note.lineSequence().firstOrNull())
            if (fact.isNotEmpty()) Text(fact, color = look.text, style = Type.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kind = if (heading == entry.kind.label) null else entry.kind.label
            Text(parts(entry.date.near(today), pet?.name?.takeIf { withPet && library.pets.size > 1 }, kind), color = look.muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entry.cost != null) Text(money(entry.cost, settings.currency), Modifier.padding(end = 6.dp), look.muted, style = Type.small)
    }
}

@Composable
fun planWhen(plan: Plan): String {
    val day = plan.due.near(today)
    return plan.dueTime?.let { plan.due.atTime(it).near(today) } ?: day
}

/** One thing to do, with a button that ticks it off. */
@Composable
fun PlanRow(plan: Plan, modifier: Modifier = Modifier, withPet: Boolean = true, plain: Boolean = false) {
    val shell = shell
    val library = library
    val pet = library.pet(plan.petId)
    val late = plan.overdue(now)
    val form = needsForm(plan.kind)
    Leaving(plan, plan.open && !form, plan.open && !plain, RoundedCornerShape(if (plain) 8.dp else Sizes.card), modifier, { shell.finish(library, plan) }) { done -> Row(
        Modifier.fillMaxWidth().heightIn(min = if (plain) 60.dp else 76.dp)
            .tap(RoundedCornerShape(if (plain) 8.dp else Sizes.card), if (plain) null else look.surface) { shell.go(Page.OnePlan(plan.id)) }
            .padding(horizontal = if (plain) 0.dp else 10.dp, vertical = if (plain) 8.dp else 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (withPet && library.pets.size > 1) Avatar(pet, 40.dp) else Hued(pet?.hue ?: 0) { Badge(kindIcon(plan.kind)) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(plan.name, color = look.text, style = if (plain) Type.row else Type.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                parts(planWhen(plan), pet?.name?.takeIf { withPet && library.pets.size > 1 }, plan.dose, library.vet(plan.vetId)?.name),
                color = if (late) look.warn else look.muted, style = Type.small,
            )
            // behind the picture of the pet one does not see what it is about
            val more = parts(if (plan.title.isNotBlank()) planLabel(plan.kind) else null, if (plan.every > 0) plan.rhythm() else null)
            if (!plain && more.isNotEmpty()) Text(more, color = look.muted, style = Type.small)
        }
        if (plan.open) CheckButton("Done with ${plan.name}", done)
    } }
}

/** Ticks it off at once, or asks first what came of it. */
fun Shell.finish(library: Library, plan: Plan) {
    if (needsForm(plan.kind)) go(Page.EntryForm(plan.kind, petId = plan.petId, planId = plan.id))
    else tick(plan.id, "${plan.name} done")
}

/** Chooses one pet, or all. */
@Composable
fun PetChips(current: Long, pets: List<Pet> = library.pets, onSelect: (Long) -> Unit) {
    if (pets.size < 2) return
    ChipLine {
        Chip("All", current == 0L) { onSelect(0) }
        for (pet in pets) Chip(pet.name, current == pet.id, leading = { Avatar(pet, 26.dp) }) { onSelect(if (current == pet.id) 0 else pet.id) }
    }
}

/** For which pets something is: one, or with [many] several at once. */
@Composable
fun PetsField(chosen: List<Long>, many: Boolean, onChange: (List<Long>) -> Unit) {
    val pets = library.pets.filter { it.present || it.id in chosen }
    if (pets.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (many) "For whom? (more than one is fine)" else "For whom?", color = look.muted, style = Type.muted.strong())
        Chips {
            for (pet in pets) Chip(pet.name, pet.id in chosen, leading = { Avatar(pet, 26.dp) }) {
                onChange(if (!many) listOf(pet.id) else if (pet.id in chosen) (chosen - pet.id).ifEmpty { chosen } else chosen + pet.id)
            }
        }
    }
}

fun pictures(n: Int) = count(n, "picture")
