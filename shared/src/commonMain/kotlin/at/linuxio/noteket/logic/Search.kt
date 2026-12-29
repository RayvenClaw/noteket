package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.Vet
import at.linuxio.noteket.data.VetQuestion

/** What a search has found, in the order in which one usually looks for something. */
data class Hits(
    val pets: List<Pet> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val vets: List<Vet> = emptyList(),
    val foods: List<Food> = emptyList(),
    val entries: List<Entry> = emptyList(),
    /** Words that are nowhere, each with the ones that were looked for in its place because they look nearly the same. */
    val instead: Map<String, List<String>> = emptyMap(),
    val questions: List<VetQuestion> = emptyList(),
) {
    val nothing get() = pets.isEmpty() && plans.isEmpty() && vets.isEmpty() && foods.isEmpty() && entries.isEmpty() && questions.isEmpty()
}

/**
 * All texts in the form they are compared in. Making it takes a moment with many entries, so it is made once for each state
 * of the library, in the background; asking it is quick enough for every letter that is typed. From the [old] one it takes
 * what is about entries that have not changed since.
 */
class SearchIndex(private val library: Library, private val imperial: Boolean = false, old: SearchIndex? = null) {
    private val days = HashMap<Long, String>()

    private fun text(vararg all: Any?) = plain(all.filterNotNull().joinToString(" "))

    private val pets = library.pets.map { it to text(it.name, it.kindOfAnimal, it.breed, it.chip, it.tag, it.passport, it.insurer, it.insuranceNumber, it.allergies, it.conditions, it.habits, it.note, it.looks) }
    private val plans = library.plans.filter { !it.done }.map { it to text(it.name, it.kind.label, it.dose, it.note, library.pet(it.petId)?.name, library.vet(it.vetId)?.name) }
    private val vets = library.vets.map { it to text(it.name, it.role, it.phone, it.phone.filter(Char::isDigit), it.address, it.email, it.note) }
    private val foods = library.foods.map { it to text(it.name, it.brand, it.type.label, it.note) }
    private val questions = library.questions.map { it to text(it.text, it.answer, library.pet(it.petId)?.name) }
    private val entries: List<Pair<Entry, String>> = old?.about(library, imperial) ?: old?.takeIf { it.fits(library, imperial) }?.entries.orEmpty().associateBy { it.first.id }.let { known ->
        library.entries.map { entry -> known[entry.id]?.takeIf { it.first == entry } ?: (entry to text(entry)) }
    }

    /** The names of pets and vets are in the text of an entry too, and weights in their unit. */
    private fun fits(library: Library, imperial: Boolean) = imperial == this.imperial && library.pets == this.library.pets && library.vets == this.library.vets

    private fun about(library: Library, imperial: Boolean) = entries.takeIf { library.entries === this.library.entries && fits(library, imperial) }

    private fun text(it: Entry): String {
        // a day has several entries, and writing it out is the slowest part
        val day = days.getOrPut(it.date.toEpochDays().toLong()) { "${it.date.text()} ${it.date.month()}" }
        return text(it.kind.label, it.heading(imperial), it.note, it.dose, it.batch, it.diagnosis, it.treatment, it.fact(library), library.pet(it.petId)?.name, library.vet(it.vetId)?.name, day)
    }

    /** Every different word there is, without numbers. Only asked for when something is found nowhere. */
    private val words by lazy {
        val all = HashSet<String>()
        for (some in listOf(pets, plans, vets, foods, questions, entries)) for ((_, text) in some) {
            var from = -1
            for (i in 0..text.length) {
                if (i < text.length && text[i].isLetter()) { if (from < 0) from = i } else if (from >= 0) {
                    if (i - from >= SHORTEST) all += text.substring(from, i)
                    from = -1
                }
            }
        }
        all
    }

    private fun known(word: String) = listOf(pets, plans, vets, foods, questions, entries).any { some -> some.any { (_, text) -> word in text } }

    /** The words that [word] was probably meant to be: those that are the fewest slips away from it. */
    private fun near(word: String): List<String> {
        if (word.length < SHORTEST || !word.all(Char::isLetter)) return emptyList()
        // most of a long word is still there with two slips in it, but not of a short one
        val most = if (word.length < 8) 1 else 2
        return words.filter { it[0] == word[0] }.map { it to slips(word, it) }.filter { it.second <= most }.groupBy { it.second }.minByOrNull { it.key }?.value.orEmpty().map { it.first }.sorted()
    }

    /** Every word must be somewhere in it. Without a word everything is found. A word that is nowhere may have a slip in it. */
    fun find(query: String): Hits {
        val words = plain(query).split(' ').filter(String::isNotBlank)
        if (words.isEmpty()) return Hits(entries = library.entries)
        val hits = find(words.map(::listOf))
        if (!hits.nothing) return hits
        val instead = words.distinct().filterNot(::known).associateWith(::near)
        // what is like nothing here is not left out silently
        if (instead.isEmpty() || instead.values.any { it.isEmpty() }) return hits
        return find(words.map { instead[it] ?: listOf(it) }).let { if (it.nothing) it else it.copy(instead = instead) }
    }

    /** One of each of these must be in it. */
    private fun find(words: List<List<String>>): Hits {
        fun <T> List<Pair<T, String>>.hits() = filter { (_, text) -> words.all { some -> some.any { it in text } } }.map { it.first }
        return Hits(pets.hits(), plans.hits(), vets.hits(), foods.hits(), entries.hits(), questions = questions.hits())
    }
}

/** Shorter words are like too many others. */
private const val SHORTEST = 4

/**
 * How many letters are wrong, missing, too many or have changed places in [typed] if it was to be [word]. Whoever has typed
 * at least five letters may not be at the end of the word yet, so what comes after them does not count.
 */
internal fun slips(typed: String, word: String): Int {
    var before = IntArray(0)
    var last = IntArray(word.length + 1) { it }
    for (i in 1..typed.length) {
        val row = IntArray(word.length + 1)
        row[0] = i
        for (j in 1..word.length) {
            row[j] = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + if (typed[i - 1] == word[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && typed[i - 1] == word[j - 2] && typed[i - 2] == word[j - 1]) row[j] = minOf(row[j], before[j - 2] + 1)
        }
        before = last
        last = row
    }
    return if (typed.length < 5) last[word.length] else last.min()
}
