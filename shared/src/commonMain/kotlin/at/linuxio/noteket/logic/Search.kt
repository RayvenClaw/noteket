package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.Vet

/** What a search has found, in the order in which one usually looks for something. */
data class Hits(
    val pets: List<Pet> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val vets: List<Vet> = emptyList(),
    val foods: List<Food> = emptyList(),
    val entries: List<Entry> = emptyList(),
) {
    val nothing get() = pets.isEmpty() && plans.isEmpty() && vets.isEmpty() && foods.isEmpty() && entries.isEmpty()
}

/**
 * All texts in the form they are compared in. Making it takes a moment with many entries, so it is made once for each state
 * of the library, in the background; asking it is quick enough for every letter that is typed.
 */
class SearchIndex(private val library: Library, imperial: Boolean = false) {
    private val days = HashMap<Long, String>()

    private fun text(vararg all: Any?) = plain(all.filterNotNull().joinToString(" "))

    private val pets = library.pets.map { it to text(it.name, it.kindOfAnimal, it.breed, it.chip, it.tag, it.passport, it.insurer, it.insuranceNumber, it.allergies, it.conditions, it.habits, it.note, it.looks) }
    private val plans = library.plans.filter { !it.done }.map { it to text(it.name, it.kind.label, it.dose, it.note, library.pet(it.petId)?.name, library.vet(it.vetId)?.name) }
    private val vets = library.vets.map { it to text(it.name, it.role, it.phone, it.phone.filter(Char::isDigit), it.address, it.email, it.note) }
    private val foods = library.foods.map { it to text(it.name, it.brand, it.type.label, it.note) }
    private val entries = library.entries.map {
        // a day has several entries, and writing it out is the slowest part
        val day = days.getOrPut(it.date.toEpochDays().toLong()) { "${it.date.text()} ${it.date.month()}" }
        it to text(it.kind.label, it.heading(imperial), it.note, it.dose, it.batch, it.diagnosis, it.treatment, it.fact(library), library.pet(it.petId)?.name, library.vet(it.vetId)?.name, day)
    }

    /** Every word must be somewhere in it. Without a word everything is found. */
    fun find(query: String): Hits {
        val words = plain(query).split(' ').filter(String::isNotBlank)
        if (words.isEmpty()) return Hits(entries = library.entries)
        fun <T> List<Pair<T, String>>.hits() = filter { (_, text) -> words.all { it in text } }.map { it.first }
        return Hits(pets.hits(), plans.hits(), vets.hits(), foods.hits(), entries.hits())
    }
}
