package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.phone.Locale
import at.linuxio.noteket.phone.phoneLocale
import kotlin.math.abs
import kotlinx.datetime.LocalDate

private const val POUND = 453.59237
private const val OUNCE = 28.349523125

/** The units a weight is typed and shown in. In the database there are only grams. */
enum class WeightUnit(val label: String, val grams: Double) {
    GRAM("g", 1.0), KILO("kg", 1000.0), OUNCES("oz", OUNCE), POUNDS("lb", POUND);

    companion object {
        /** The units to choose from, small one first. */
        fun of(imperial: Boolean) = if (imperial) listOf(OUNCES, POUNDS) else listOf(GRAM, KILO)

        /** The one that fits a weight. */
        fun fitting(grams: Double, imperial: Boolean): WeightUnit =
            if (imperial) if (grams < POUND) OUNCES else POUNDS else if (grams < 1000) GRAM else KILO
    }
}

/** "4.35 kg", "820 g", and "34.6 g": of a budgie half a gram counts. */
fun weight(grams: Double, imperial: Boolean = false, locale: Locale = phoneLocale()): String {
    val unit = WeightUnit.fitting(grams, imperial)
    return number(grams / unit.grams, if (unit == WeightUnit.GRAM) (if (grams < 100) 1 else 0) else if (unit == WeightUnit.OUNCES) 1 else 2, locale) + " " + unit.label
}

/** A difference, always with its sign: "+120 g", "−0.4 kg". It is told in the unit of the weight itself if that says enough. */
fun weightChange(grams: Double, imperial: Boolean = false, locale: Locale = phoneLocale()): String {
    val size = abs(grams)
    val sign = if (size < if (imperial) OUNCE / 20 else 0.05) "±" else if (grams > 0) "+" else "−"
    return sign + weight(size, imperial, locale)
}

/** What the pet of [entry] weighed the last time before it. One that is not saved yet, without an id, is the latest of its day. */
fun Library.weightBefore(entry: Entry): Entry? {
    val order = compareBy<Entry>({ it.date }, { it.time }, { it.id })
    val new = entry.id == 0L
    return weights(entry.petId).lastOrNull { it.id != entry.id && (if (new) it.date <= entry.date else order.compare(it, entry) < 0) }
}

data class Trend(
    val latest: Entry,
    val previous: Entry?,
    /** Something about it that should be looked at, in one sentence. */
    val concern: String?,
) {
    val change get() = previous?.let { latest.value!! - it.value!! }
}

fun Library.trend(pet: Pet, today: LocalDate): Trend? {
    val all = weights(pet.id)
    val latest = all.lastOrNull() ?: return null
    return Trend(latest, all.dropLast(1).lastOrNull(), concern(pet, all, today))
}

/** So much more or less than [before] is more likely a slip, such as 45 kg for 4.5 kg, than what [grams] says about the pet. */
fun Pet.unlikely(grams: Double, on: LocalDate, before: Entry): Boolean {
    val was = before.value ?: return false
    val grown = birthday != null && daysBetween(birthday, before.date) > 550 && daysBetween(before.date, on) < 730
    // a young one, or one of which nobody knows, may well weigh twice as much by now
    return grams < was / 1.4 || grams > was * if (grown) 1.4 else 3.0
}

/**
 * What each weight counts as when they are compared. One that stands out while those before and after it agree was a restless
 * pet or a slip, and says nothing about how it was: the one in the middle of the three is taken. The latest is what it is.
 */
private fun steady(all: List<Entry>): List<Double> = all.mapIndexed { i, entry ->
    val before = all.getOrNull(i - 1)
    val after = all.getOrNull(i + 1)
    val own = entry.value!!
    if (before == null || after == null || daysBetween(before.date, after.date) > 100) return@mapIndexed own
    val low = minOf(before.value!!, after.value!!)
    val high = maxOf(before.value, after.value)
    if (high > low * 1.03) own else own.coerceIn(low, high)
}

/**
 * A pet that gets lighter without a diet is the sign of many illnesses, and it is easily missed when one sees it every day.
 * So 5 % within about a month and 10 % within about a quarter are told, and 8 % within a year if it still goes on: cats with
 * ill kidneys lose about that much in the year before anybody knows (Freeman and others, J Vet Intern Med 2016). A pet that
 * shall lose weight is left alone as long as it does: only what it loses once it weighs no more than it should counts.
 */
private fun concern(pet: Pet, all: List<Entry>, today: LocalDate): String? {
    val latest = all.last()
    val now = latest.value!!
    val min = pet.weightMin
    val max = pet.weightMax
    if (min != null && now < min) return "Below its target weight"
    if (daysBetween(latest.date, today) <= 45) {
        val steady = steady(all)
        /** The most it weighed in the [days] before, with its day. */
        fun most(days: Long) = all.indices.filter { all[it].date < latest.date && daysBetween(all[it].date, latest.date) <= days && (max == null || steady[it] <= max) }.maxByOrNull { steady[it] }
        fun told(lost: Double, at: Int) = "Lost ${number(lost, 0)} % since ${all[at].date.text()}. Worth asking a vet."
        for ((days, share) in listOf(40L to 5.0, 100L to 10.0)) {
            val at = most(days) ?: continue
            val lost = (1 - now / steady[at]) * 100
            if (lost >= share) return told(lost, at)
        }
        // slowly: here one weight alone says too little, so it is the middle one of the last three
        val last = all.takeLast(3)
        val at = most(365)
        if (at != null && last.size == 3 && daysBetween(last.first().date, latest.date) <= 100) {
            val level = last.map { it.value!! }.sorted()[1]
            val lost = (1 - level / steady[at]) * 100
            val before = all.indices.lastOrNull { daysBetween(all[it].date, latest.date) >= 90 }
            if (lost >= 8 && before != null && level < steady[before] * 0.985) return told(lost, at)
        }
    }
    if (max != null && now > max) return "Above its target weight"
    return null
}
