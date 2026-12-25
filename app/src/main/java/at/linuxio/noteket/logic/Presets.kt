package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Repo.Companion.DAY
import at.linuxio.noteket.data.Species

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

/** Titles used before for this kind, most used first, then the usual ones. */
fun Library.suggestions(kind: Kind, species: Species?): List<String> {
    // each moment is another one
    if (kind == Kind.NOTE) return emptyList()
    val ids = pets.filter { species == null || it.species == species }.map { it.id }.toSet()
    val used = (entries.filter { it.kind == kind && it.petId in ids }.map { it.title } + plans.filter { it.kind == kind && it.petId in ids }.map { it.title })
        .filter(String::isNotBlank).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(6)
    return (used + presets(kind, species)).distinctBy(::plain).take(10)
}

/** When the phone says so, if nobody chooses anything else: minutes before. */
fun usualReminders(kind: Kind): List<Int> = when (kind) {
    Kind.VET -> listOf(DAY, 120)
    Kind.VACCINE -> listOf(14 * DAY, 0)
    else -> listOf(0)
}
