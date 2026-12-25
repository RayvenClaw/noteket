package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Diet
import at.linuxio.noteket.data.Food
import at.linuxio.noteket.data.Library
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// How long the food will do. A food knows how much was there on some morning; what is eaten since then follows from
// what each pet gets a day.

fun Diet.active(day: LocalDate) = since <= day && (until == null || day <= until)

/** The diets that count: those of pets that are still here. */
private fun Library.eaters(foodId: Long): List<Diet> {
    val here = pets.filter { it.present }.map { it.id }.toSet()
    return diets.filter { it.foodId == foodId && it.petId in here && (it.perDay ?: 0.0) > 0 }
}

/** Grams that go every day. */
fun Library.perDay(food: Food, day: LocalDate): Double = eaters(food.id).filter { it.active(day) }.sumOf { it.perDay!! }

/** What is left on the morning of [day]; null if nobody has said how much there was. */
fun Library.left(food: Food, day: LocalDate): Double? {
    val start = food.stockDay ?: return null
    var left = food.stock ?: return null
    val eaters = eaters(food.id)
    var at = start
    while (at < day && left > 0) {
        left -= eaters.filter { it.active(at) }.sumOf { it.perDay!! }
        at = at.plusDays(1)
    }
    return left.coerceAtLeast(0.0)
}

/** The day on which there is not enough any more; null if that is not known or more than two years away. */
fun Library.runsOut(food: Food, today: LocalDate): LocalDate? {
    var left = food.stock ?: return null
    var at = food.stockDay ?: return null
    val eaters = eaters(food.id)
    val end = today.plusYears(2)
    while (at < end) {
        val need = eaters.filter { it.active(at) }.sumOf { it.perDay!! }
        if (need > 0 && left < need - 1e-6) return at
        left -= need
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
    val soon = out != null && ChronoUnit.DAYS.between(today, out) <= (food.warn ?: 3)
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
