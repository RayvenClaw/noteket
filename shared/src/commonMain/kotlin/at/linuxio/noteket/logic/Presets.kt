package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Species
import kotlin.math.pow
import kotlinx.datetime.LocalDate

/** In minutes. */
const val DAY = 24 * 60

// What usually is typed into the title of something. What the user has typed before comes first.

fun presets(kind: Kind, species: Species?): List<String> = when (kind) {
    Kind.VET -> listOf("Check-up", "Vaccination", "Illness", "Injury", "Teeth", "Blood test", "Operation", "Follow-up")
    Kind.VACCINE -> when (species) {
        Species.DOG -> listOf("Rabies", "Distemper, hepatitis, parvo", "Leptospirosis", "Kennel cough", "Lyme disease")
        Species.CAT -> listOf("Rabies", "Panleukopenia and cat flu", "Leukaemia")
        Species.RABBIT -> listOf("Myxomatosis and RHD", "RHD2")
        Species.FERRET -> listOf("Distemper", "Rabies")
        Species.HORSE -> listOf("Tetanus", "Influenza", "Herpes", "West Nile virus")
        Species.CHICKEN -> listOf("Newcastle disease", "Marek's disease")
        else -> emptyList()
    }
    Kind.PARASITE -> listOf("Worms", "Ticks and fleas", "Mites", "Stool sample")
    Kind.SYMPTOM -> listOf("Vomiting", "Diarrhoea", "Does not eat", "Limping", "Itching", "Coughing", "Wound", "Tick bite", "Tired", "Seizure")
    Kind.CARE -> when (species) {
        Species.DOG -> listOf("Nails", "Brushing", "Bath", "Teeth", "Ears", "Haircut")
        Species.CAT -> listOf("Nails", "Brushing", "Litter box", "Teeth", "Ears")
        Species.FISH -> listOf("Water change", "Filter", "Water test", "Glass")
        Species.HORSE -> listOf("Hooves", "Teeth", "Brushing")
        Species.TURTLE, Species.REPTILE, Species.AMPHIBIAN -> listOf("Terrarium", "Water", "UV lamp", "Bath", "Nails")
        Species.BIRD, Species.CHICKEN -> listOf("Cage", "Bath", "Nails")
        else -> listOf("Nails", "Cage", "Brushing", "Teeth")
    }
    Kind.FOOD -> listOf("New food", "Treat", "Drinks a lot", "Stole something")
    Kind.PURCHASE -> listOf("Food", "Toys", "Accessories", "Litter", "Insurance", "Boarding", "Training")
    Kind.NOTE -> emptyList()
    else -> emptyList()
}

/** After so many days a title counts half as much: the medicine of last year is not the one of today. */
private const val HALF = 60.0

/** What was written about this very pet counts so many times as much as what was written about another one of its kind. */
private const val OWN = 4.0

/** Titles used before for this kind, first those used often and lately, above all for the pet [petId]; then the usual ones. */
fun Library.suggestions(kind: Kind, species: Species?, petId: Long?, today: LocalDate): List<String> {
    // each moment is another one
    if (kind == Kind.NOTE) return emptyList()
    val ids = pets.filter { species == null || it.species == species }.map { it.id }.toSet()
    val counts = LinkedHashMap<String, Double>()
    fun count(title: String, pet: Long, day: LocalDate) {
        if (title.isBlank()) return
        val age = daysBetween(day, today).coerceAtLeast(0)
        counts[title] = (counts[title] ?: 0.0) + (if (pet == petId) OWN else 1.0) * 0.5.pow(age / HALF)
    }
    for (entry in entries) if (entry.kind == kind && entry.petId in ids) count(entry.title, entry.petId, entry.date)
    // what is still planned is as good as written down today
    for (plan in plans) if (plan.kind == kind && plan.petId in ids) count(plan.title, plan.petId, if (plan.open) today else plan.due)
    val used = counts.entries.sortedByDescending { it.value }.map { it.key }.take(6)
    return (used + presets(kind, species)).distinctBy(::plain).take(10)
}

/** When the phone says so, if nobody chooses anything else: minutes before. */
fun usualReminders(kind: Kind): List<Int> = when (kind) {
    Kind.VET -> listOf(DAY, 120)
    Kind.VACCINE -> listOf(14 * DAY, 0)
    else -> listOf(0)
}
