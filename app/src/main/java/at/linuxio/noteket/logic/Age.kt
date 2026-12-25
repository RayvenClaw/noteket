package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Size
import at.linuxio.noteket.data.Species
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** "3 years 2 months", "5 months", "3 weeks", "12 days". */
fun age(from: LocalDate, on: LocalDate): String {
    if (on < from) return "not born yet"
    val time = Period.between(from, on)
    val days = ChronoUnit.DAYS.between(from, on)
    return when {
        days < 21 -> count(days, "day")
        time.years == 0 && time.months < 3 -> count(days / 7, "week")
        time.years == 0 -> count(time.months, "month")
        time.months == 0 || time.years >= 15 -> count(time.years, "year")
        else -> "${count(time.years, "year")} ${count(time.months, "month")}"
    }
}

/** How old it is, or became. */
fun Pet.age(today: LocalDate): String? {
    val birthday = birthday ?: return null
    return (if (birthdayGuess) "about " else "") + age(birthday, died ?: today)
}

fun Pet.years(on: LocalDate): Double? = birthday?.let { ChronoUnit.DAYS.between(it, on) / 365.25 }

/**
 * The usual rule of thumb for cats and dogs: the first year counts 15, the second 9, and every other one 4 for a cat
 * or a small dog and more for a larger one. For other animals there is no rule worth telling.
 */
fun Pet.humanYears(today: LocalDate): Int? {
    val years = years(died ?: today)?.takeIf { it >= 0 } ?: return null
    val later = when (species) {
        Species.CAT -> 4.0
        Species.DOG -> when (size) {
            Size.SMALL -> 4.0
            Size.MEDIUM, null -> 5.0
            Size.LARGE -> 6.0
            Size.GIANT -> 7.0
        }
        else -> return null
    }
    return when {
        years < 1 -> 15 * years
        years < 2 -> 15 + 9 * (years - 1)
        else -> 24 + later * (years - 2)
    }.roundToInt()
}

/** The next time this day of the year comes round, today included; the 29th of February is the 28th in other years. */
fun nextAnniversary(day: LocalDate, today: LocalDate): LocalDate {
    val years = (today.year - day.year).coerceAtLeast(1).toLong()
    val next = day.plusYears(years)
    return if (next < today) day.plusYears(years + 1) else next
}
