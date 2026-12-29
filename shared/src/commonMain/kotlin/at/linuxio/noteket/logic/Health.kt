package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Sex
import at.linuxio.noteket.data.Species
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth

// What follows from what was written down about a pet's health.

/** Dogs and cats at rest breathe 15 to 30 times a minute. */
const val MANY_BREATHS = 30

/** Above this a dog or a cat has a fever, in °C: 38.1 to 39.2 is normal for a cat, 37.5 to 39.2 for a dog (MSD Veterinary Manual). */
const val FEVER = 39.2

/** For how long breaths are counted, in milliseconds. */
const val COUNTING = 30_000L

/**
 * Breaths a minute from the moments at which somebody tapped, in milliseconds; null if there are too few to say. What lies
 * between the first and the last tap counts, so it does not matter where in a breath the time began or ended.
 */
fun breaths(taps: List<Long>): Double? {
    if (taps.size < 3) return null
    val span = taps.last() - taps.first()
    return if (span <= 0) null else (taps.size - 1) * 60_000.0 / span
}

/** How often the same symptom was noticed in each of the twelve months up to [end], oldest first. */
fun Library.often(entry: Entry, end: LocalDate): List<Pair<YearMonth, Int>> {
    val what = plain(entry.title)
    val months = generateSequence(end.yearMonth) { it.minusMonth() }.take(12).toList().reversed()
    if (what.isBlank()) return months.map { it to 0 }
    val by = entriesOf(entry.petId).filter { it.kind == entry.kind && plain(it.title) == what }.groupingBy { it.date.yearMonth }.eachCount()
    return months.map { it to (by[it] ?: 0) }
}

/**
 * When a dog will probably be in heat again, from how long it took the last times. Only for dogs: a cat is in heat every few
 * weeks for half of the year. null if there is too little to go by, or if that day is long over and nobody wrote it down.
 */
fun Library.nextHeat(pet: Pet, today: LocalDate): LocalDate? {
    if (pet.species != Species.DOG || pet.sex == Sex.MALE || pet.neutered || !pet.present) return null
    val days = entriesOf(pet.id).filter { it.kind == Kind.HEAT }.map { it.date }.distinct().sorted()
    // two entries about the same heat are closer to each other, and further apart if one was forgotten in between
    val gaps = days.zipWithNext(::daysBetween).filter { it in 100..450 }.takeLast(3)
    if (gaps.isEmpty()) return null
    return days.last().plusDays(gaps.average().toLong()).takeIf { daysBetween(it, today) <= 60 }
}
