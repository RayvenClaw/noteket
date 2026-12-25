package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Measure
import java.text.Normalizer
import java.util.Locale

// What an entry says about itself, for lists, reports, notifications and the search.

val severities = listOf("Mild", "Moderate", "Severe")
val appetites = listOf("Hardly ate", "Ate a little", "Ate well")
val conditions = listOf(
    "Emaciated", "Very thin", "Thin", "Slightly thin", "Ideal", "Slightly heavy", "Overweight", "Heavy", "Obese",
)

/** Its title, or what it is if it has none. */
fun Entry.heading(imperial: Boolean = false): String = when {
    kind == Kind.WEIGHT && value != null -> weight(value, imperial)
    kind == Kind.MEASURE && value != null -> {
        val what = if (measure == null || measure == Measure.OTHER) title.ifBlank { "Measurement" } else measure.label
        "$what ${number(value)} ${if (measure == Measure.OTHER) "" else measure?.unit.orEmpty()}".trim()
    }
    title.isNotBlank() -> title
    else -> kind.label
}

/** The most telling thing about it in a few words. */
fun Entry.fact(library: Library): String = when (kind) {
    Kind.WEIGHT -> score?.let { conditions.getOrNull(it - 1) }.orEmpty()
    Kind.VET -> parts(diagnosis, library.vet(vetId)?.name)
    Kind.VACCINE -> until?.let { "protects until ${it.text()}" }.orEmpty()
    Kind.MEDICINE, Kind.PARASITE -> dose
    Kind.SYMPTOM -> parts(score?.let { severities.getOrNull(it - 1) }, until?.let { "gone since ${it.text()}" })
    Kind.FOOD -> score?.let { appetites.getOrNull(it - 1) }.orEmpty()
    Kind.HEAT -> until?.let { "until ${it.text()}" }.orEmpty()
    else -> ""
}

private val marks = Regex("\\p{Mn}+")

/** Without accents and capitals, so that "leon" finds "León". */
fun plain(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").replace("ß", "ss").lowercase(Locale.ROOT)

/** Every word must be somewhere in it. */
fun Library.search(query: String): List<Entry> {
    val words = plain(query).split(Regex("\\s+")).filter(String::isNotEmpty)
    if (words.isEmpty()) return entries
    return entries.filter { entry ->
        val text = plain(
            listOf(
                entry.kind.label, entry.heading(), entry.title, entry.note, entry.dose, entry.batch, entry.diagnosis, entry.treatment,
                pet(entry.petId)?.name, vet(entry.vetId)?.name, entry.date.text(), entry.date.month(), fact(entry),
            ).joinToString(" "),
        )
        words.all { it in text }
    }
}

private fun Library.fact(entry: Entry) = entry.fact(this)
