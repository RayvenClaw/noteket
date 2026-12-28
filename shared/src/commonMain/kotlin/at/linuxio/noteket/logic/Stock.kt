package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Diet
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.Library
import kotlinx.datetime.LocalDate

// How long the food will do. A food knows how much was there on some morning; what is eaten since then follows from
// what each pet gets a day.

fun Diet.active(day: LocalDate) = since <= day && (until == null || day <= until)

/** The diets that count: those of pets that are still here. */
private fun Library.eaters(foodId: Long): List<Diet> {
    val here = pets.filter { it.present }.map { it.id }.toSet()
    return diets.filter { it.foodId == foodId && it.petId in here && (it.perDay ?: 0.0) > 0 }
}

/** What [eaters] get, asked for one day after the other. It is the same until one of them begins or ends, and is summed up only then. */
private class Need(private val eaters: List<Diet>, from: LocalDate) {
    private var grams = 0.0
    /** When it will be another amount; null: never. */
    private var next: LocalDate? = from

    fun on(day: LocalDate): Double {
        val change = next
        if (change != null && day >= change) {
            grams = eaters.filter { it.active(day) }.sumOf { it.perDay!! }
            next = eaters.flatMap { listOfNotNull(it.since, it.until?.plusDays(1)) }.filter { it > day }.minOrNull()
        }
        return grams
    }

    /** Nobody gets any of it from here on. */
    val over get() = grams == 0.0 && next == null
}

/** Grams that go every day. */
fun Library.perDay(food: Food, day: LocalDate): Double = eaters(food.id).filter { it.active(day) }.sumOf { it.perDay!! }

/** What is left on the morning of [day]; null if nobody has said how much there was. */
fun Library.left(food: Food, day: LocalDate): Double? {
    val start = food.stockDay ?: return null
    var left = food.stock ?: return null
    val need = Need(eaters(food.id), start)
    var at = start
    while (at < day && left > 0) {
        left -= need.on(at)
        if (need.over) break
        at = at.plusDays(1)
    }
    return left.coerceAtLeast(0.0)
}

/** The day on which there is not enough any more; null if that is not known or more than two years away. */
fun Library.runsOut(food: Food, today: LocalDate): LocalDate? {
    var left = food.stock ?: return null
    var at = food.stockDay ?: return null
    val need = Need(eaters(food.id), at)
    val end = today.plusYears(2)
    while (at < end) {
        val grams = need.on(at)
        if (need.over) return null
        if (grams > 0 && left < grams - 1e-6) return at
        left -= grams
        at = at.plusDays(1)
    }
    return null
}

/** A new package: what was left counts as well. */
fun Library.refill(food: Food, grams: Double, today: LocalDate): Food =
    food.copy(stock = (left(food, today) ?: 0.0) + grams, stockDay = today)

/** "Runs out in 5 days", and whether that is soon. */
fun Library.stockLine(food: Food, today: LocalDate): Pair<String, Boolean>? {
    val left = left(food, today) ?: return null
    val out = runsOut(food, today)
    val soon = out != null && daysBetween(today, out) <= (food.warn ?: 3)
    val when_ = when {
        out == null -> if (perDay(food, today) > 0) "enough for more than two years" else null
        out <= today -> "used up"
        else -> "runs out ${out.away(today)}"
    }
    return parts("${weight(left)} left", when_) to soon
}

/** Kilocalories a day from all it gets, if every food tells how many it has; treats included. */
fun Library.kcalPerDay(petId: Long, day: LocalDate): Int? {
    val all = diets.filter { it.petId == petId && it.active(day) && (it.perDay ?: 0.0) > 0 }
    if (all.isEmpty()) return null
    return all.sumOf { (food(it.foodId)?.kcal ?: return null) * it.perDay!! / 100 }.toInt()
}
