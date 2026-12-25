package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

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

/** "4.35 kg", "820 g". */
fun weight(grams: Double, imperial: Boolean = false, locale: Locale = Locale.getDefault()): String {
    val unit = WeightUnit.fitting(grams, imperial)
    return number(grams / unit.grams, if (unit == WeightUnit.GRAM) 0 else if (unit == WeightUnit.OUNCES) 1 else 2, locale) + " " + unit.label
}

/** A difference, always with its sign: "+120 g", "−0.4 kg". It is told in the unit of the weight itself if that says enough. */
fun weightChange(grams: Double, imperial: Boolean = false, locale: Locale = Locale.getDefault()): String {
    val size = abs(grams)
    val sign = if (size < 0.5) "±" else if (grams > 0) "+" else "−"
    return sign + weight(size, imperial, locale)
}

fun Library.weights(petId: Long): List<Entry> =
    entries.filter { it.petId == petId && it.kind == Kind.WEIGHT && it.value != null }.sortedWith(compareBy({ it.date }, { it.time }, { it.id }))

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

/**
 * A pet that gets lighter without a diet is the sign of many illnesses, and it is easily missed when one sees it every day.
 * So 5 % within about a month and 10 % within about a quarter are told; a pet that shall lose weight is left alone until it
 * weighs too little.
 */
private fun concern(pet: Pet, all: List<Entry>, today: LocalDate): String? {
    val latest = all.last()
    val now = latest.value!!
    val min = pet.weightMin
    val max = pet.weightMax
    if (min != null && now < min) return "Below its target weight"
    val shallLose = max != null && all.any { it.value!! > max }
    if (!shallLose && ChronoUnit.DAYS.between(latest.date, today) <= 45) {
        for ((days, share) in listOf(40L to 5.0, 100L to 10.0)) {
            val most = all.filter { it.date < latest.date && ChronoUnit.DAYS.between(it.date, latest.date) <= days }.maxByOrNull { it.value!! } ?: continue
            val lost = (1 - now / most.value!!) * 100
            if (lost >= share) return "Lost ${number(lost, 0)} % since ${most.date.text()}. Worth asking a vet."
        }
    }
    if (max != null && now > max) return "Above its target weight"
    return null
}
