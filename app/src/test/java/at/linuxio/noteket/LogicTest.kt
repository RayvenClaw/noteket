package at.linuxio.noteket

import at.linuxio.noteket.backup.Names
import at.linuxio.noteket.data.*
import at.linuxio.noteket.logic.*
import at.linuxio.noteket.ui.Cut
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import java.util.Locale
import at.linuxio.noteket.ui.Motion
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Spot
import at.linuxio.noteket.ui.Lens
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun day(text: String): LocalDate = LocalDate.parse(text)
    private fun at(text: String): LocalDateTime = LocalDateTime.parse(text)
    private fun clock(text: String): LocalTime = LocalTime.parse(text)
    private val german = Locale.GERMANY
    private val nine = LocalTime.of(9, 0)

    // ---- ages ----

    @Test fun `ages are told in the unit that fits`() {
        val today = day("2026-12-25")
        assertEquals("5 days", age(day("2026-12-20"), today))
        assertEquals("1 day", age(day("2026-12-24"), today))
        assertEquals("5 weeks", age(day("2026-11-20"), today))
        assertEquals("5 months", age(day("2026-07-20"), today))
        assertEquals("1 year", age(day("2025-12-20"), today))
        assertEquals("3 years 2 months", age(day("2023-10-20"), today))
        assertEquals("16 years", age(day("2010-06-20"), today))
        assertEquals("not born yet", age(day("2027-01-01"), today))
    }

    @Test fun `a dead pet stays as old as it became`() {
        val pet = Pet(birthday = day("2010-01-01"), died = day("2020-07-01"))
        assertEquals("10 years 6 months", pet.age(day("2026-12-25")))
        assertFalse(pet.present)
    }

    @Test fun `human years only where there is a rule`() {
        val today = day("2026-06-01")
        assertEquals(24, Pet(species = Species.CAT, birthday = day("2024-06-01")).humanYears(today))
        assertEquals(56, Pet(species = Species.CAT, birthday = day("2016-06-01")).humanYears(today))
        assertTrue(Pet(species = Species.DOG, size = Size.GIANT, birthday = day("2016-06-01")).humanYears(today)!! > Pet(species = Species.DOG, size = Size.SMALL, birthday = day("2016-06-01")).humanYears(today)!!)
        assertNull(Pet(species = Species.FISH, birthday = day("2024-06-01")).humanYears(today))
        assertNull(Pet(species = Species.CAT).humanYears(today))
    }

    @Test fun `birthdays come once a year, also those of the 29th of February`() {
        assertEquals(day("2026-12-25"), nextAnniversary(day("2020-12-25"), day("2026-12-25")))
        assertEquals(day("2027-12-24"), nextAnniversary(day("2020-12-24"), day("2026-12-25")))
        assertEquals(day("2027-02-28"), nextAnniversary(day("2024-02-29"), day("2026-12-25")))
        assertEquals(day("2028-02-29"), nextAnniversary(day("2024-02-29"), day("2027-03-01")))
        // the day of birth itself is no birthday
        assertEquals(day("2027-12-25"), nextAnniversary(day("2026-12-25"), day("2026-12-25")))
    }

    // ---- plans ----

    private fun plan(due: String, time: String? = null, every: Int = 1, unit: Every = Every.DAY) =
        Plan(id = 1, petId = 1, kind = Kind.MEDICINE, title = "Tablet", due = day(due), anchor = day(due), dueTime = time?.let(::clock), every = every, unit = unit)

    @Test fun `something that happens once is over when it is done`() {
        val done = plan("2026-12-25", "10:00", every = 0).advance(at("2026-12-25T10:05"))
        assertTrue(done.done)
        assertFalse(done.open)
    }

    @Test fun `a daily tablet goes on to the next day, early or late`() {
        val plan = plan("2026-12-25", "18:00")
        assertEquals(day("2026-12-26"), plan.advance(at("2026-12-25T17:30")).due)
        assertEquals(day("2026-12-26"), plan.advance(at("2026-12-25T22:00")).due)
    }

    @Test fun `several times a day follow each other`() {
        val plan = plan("2026-12-25", "08:00").copy(times = listOf(clock("08:00"), clock("13:00"), clock("20:00")))
        val second = plan.advance(at("2026-12-25T08:01"))
        assertEquals(day("2026-12-25") to clock("13:00"), second.due to second.dueTime)
        val third = second.advance(at("2026-12-25T13:01"))
        assertEquals(clock("20:00"), third.dueTime)
        val next = third.advance(at("2026-12-25T20:01"))
        assertEquals(day("2026-12-26") to clock("08:00"), next.due to next.dueTime)
    }

    @Test fun `whoever comes back after days does not have to tick off each of them`() {
        val plan = plan("2026-12-20", "08:00").copy(times = listOf(clock("08:00"), clock("20:00")))
        val next = plan.advance(at("2026-12-25T14:00"))
        // the turn of this morning is still open, all before it are not asked for
        assertEquals(day("2026-12-25") to clock("08:00"), next.due to next.dueTime)
        val then = next.advance(at("2026-12-25T14:01"))
        assertEquals(day("2026-12-25") to clock("20:00"), then.due to then.dueTime)
    }

    @Test fun `the 31st stays the 31st`() {
        var plan = plan("2027-01-31", unit = Every.MONTH)
        plan = plan.advance(at("2027-01-31T12:00"))
        assertEquals(day("2027-02-28"), plan.due)
        plan = plan.advance(at("2027-02-28T12:00"))
        assertEquals(day("2027-03-31"), plan.due)
    }

    @Test fun `every third month counts from the first day`() {
        val plan = plan("2026-11-30", every = 3, unit = Every.MONTH)
        assertEquals(day("2027-02-28"), plan.dayAfter(day("2026-11-30")))
        assertEquals(day("2027-05-30"), plan.dayAfter(day("2027-02-28")))
    }

    @Test fun `counted from the day it was done`() {
        val plan = plan("2026-12-01", every = 6, unit = Every.WEEK).copy(fromDone = true)
        val next = plan.advance(at("2026-12-25T12:00"))
        assertEquals(day("2027-02-05"), next.due)
        assertEquals(day("2027-02-05"), next.anchor)
    }

    @Test fun `leaving out the one of tomorrow does not lead to tomorrow again`() {
        val daily = plan("2026-12-26").copy(fromDone = true)
        assertEquals(day("2026-12-27"), daily.advance(at("2026-12-25T12:00"), skipped = true).due)
        // done a day early is another thing
        assertEquals(day("2026-12-26"), daily.advance(at("2026-12-25T12:00")).due)
        // late, it counts from today
        assertEquals(day("2027-01-01"), plan("2026-12-20", every = 7).copy(fromDone = true).advance(at("2026-12-25T12:00"), skipped = true).due)
    }

    @Test fun `what was put off beyond its last day is still in the calendar`() {
        val plan = plan("2026-12-24").copy(last = day("2026-12-25"))
        assertEquals(listOf(day("2026-12-24"), day("2026-12-25")), plan.days(day("2026-12-01"), day("2026-12-31")))
        assertEquals(listOf(day("2026-12-28")), plan.copy(due = day("2026-12-28")).days(day("2026-12-01"), day("2026-12-31")))
    }

    @Test fun `it ends after its last day`() {
        val plan = plan("2026-12-24").copy(last = day("2026-12-25"))
        val next = plan.advance(at("2026-12-24T12:00"))
        assertFalse(next.done)
        assertTrue(next.advance(at("2026-12-25T12:00")).done)
    }

    @Test fun `what was taken is missing in the package`() {
        val plan = plan("2026-12-25").copy(times = listOf(clock("08:00"), clock("20:00")), dueTime = clock("08:00"), stock = 10.0, perDose = 0.5)
        assertEquals(10, plan.daysLeft())
        assertEquals(9.5, plan.tick(at("2026-12-25T08:00")).stock!!, 1e-9)
        assertEquals(0.0, plan.copy(stock = 0.2).tick(at("2026-12-25T08:00")).stock!!, 1e-9)
        assertNull(plan.copy(stock = null).daysLeft())
    }

    @Test fun `a package that does until the last day is not running low`() {
        val twice = plan("2026-12-25", "08:00").copy(times = listOf(clock("08:00"), clock("20:00")), perDose = 1.0, last = day("2026-12-28"))
        assertTrue(twice.copy(stock = 8.0).lasts())
        assertFalse(twice.copy(stock = 7.0).lasts())
        // in the evening of the first day there is one turn less to come
        assertTrue(twice.copy(stock = 7.0, dueTime = clock("20:00")).lasts())
        assertFalse(twice.copy(stock = 800.0, last = null).lasts())
        fun told(plan: Plan) = Library(pets = listOf(mimi), plans = listOf(plan)).moments(nine, true, at("2026-12-24T12:00")).any { it.tag.startsWith("stock") }
        assertFalse(told(twice.copy(stock = 8.0)))
        assertTrue(told(twice.copy(stock = 7.0)))
    }

    @Test fun `medicine that is used up soon`() {
        val today = day("2026-12-25")
        val daily = plan("2026-12-25").copy(perDose = 0.5)
        assertEquals("Enough for 5 more days", daily.copy(stock = 2.5).stockLine(today))
        assertEquals("Enough for 1 more day", daily.copy(stock = 0.5).stockLine(today))
        assertEquals("Not enough for the next time", daily.copy(stock = 0.0).stockLine(today))
        assertNull(daily.copy(stock = 3.0).stockLine(today))
        assertNull(daily.copy(stock = null).stockLine(today))
        // a slip of the finger is no reason to fall over
        val much = daily.copy(stock = 9_999_999.0, perDose = 0.0001)
        assertNull(much.stockLine(today))
        assertTrue(Library(pets = listOf(mimi), plans = listOf(much)).moments(nine, true, at("2026-12-24T12:00")).isNotEmpty())
        assertNull(daily.copy(stock = 1.0, paused = true).stockLine(today))
        assertNull(daily.copy(stock = 1.0, last = day("2026-12-26")).stockLine(today))
    }

    @Test fun `one tablet left for this evening is not none`() {
        val twice = plan("2026-12-25", "20:00").copy(times = listOf(clock("08:00"), clock("20:00")), perDose = 1.0)
        assertEquals("Enough for 1 more time", twice.copy(stock = 1.0).stockLine(day("2026-12-25")))
        assertEquals("Not enough for the next time", twice.copy(stock = 0.5).stockLine(day("2026-12-25")))
        fun told(stock: Double) = Library(pets = listOf(mimi), plans = listOf(twice.copy(stock = stock))).moments(nine, true, at("2026-12-24T12:00")).first { it.tag.startsWith("stock") }.text
        assertEquals("Not enough for the next time", told(0.0))
        assertEquals("Enough for 1 more time", told(1.0))
        assertEquals("Enough for 5 more days", told(40.0))
    }

    @Test fun `a weight is compared with the one before it`() {
        val pet = mimi.id
        val old = Entry(1, pet, Kind.WEIGHT, day("2026-01-10"), value = 4000.0)
        val new = Entry(2, pet, Kind.WEIGHT, day("2026-12-10"), value = 5000.0)
        val library = Library(pets = listOf(mimi), entries = listOf(new, old))
        assertNull(library.weightBefore(old))
        assertEquals(old, library.weightBefore(new))
        // written down later than it was weighed
        assertEquals(old, library.weightBefore(Entry(0, pet, Kind.WEIGHT, day("2026-06-01"))))
        assertEquals(new, library.weightBefore(Entry(0, pet, Kind.WEIGHT, day("2026-12-10"))))
    }

    @Test fun `ticked off later than it was done`() {
        val now = at("2026-12-25T14:00")
        val nails = plan("2026-12-20", every = 6, unit = Every.WEEK).copy(fromDone = true)
        assertEquals(day("2027-02-01"), nails.tick(day("2026-12-21"), now).due)
        assertEquals(nails.tick(now), nails.tick(day("2026-12-25"), now))
        // forgotten since the 20th, but given on the 23rd: the 24th is still open
        val daily = plan("2026-12-20").copy(stock = 10.0, perDose = 1.0)
        assertEquals(day("2026-12-24") to 9.0, daily.tick(day("2026-12-23"), now).let { it.due to it.stock })
        assertEquals(day("2026-12-21"), daily.tick(day("2026-12-20"), now).due)
        val twice = plan("2026-12-24", "08:00").copy(times = listOf(clock("08:00"), clock("20:00")))
        assertEquals(day("2026-12-24") to clock("20:00"), twice.tick(day("2026-12-24"), now).let { it.due to it.dueTime })
        assertTrue(plan("2026-12-20", every = 0).tick(day("2026-12-19"), now).done)
        assertTrue(daily.copy(last = day("2026-12-23")).tick(day("2026-12-23"), now).done)
    }

    // ---- health ----

    @Test fun `breaths a minute from taps`() {
        assertEquals(20.0, breaths((0L..9L).map { it * 3000 })!!, 1e-9)
        // when the time ends in the middle of a breath does not matter
        assertEquals(24.0, breaths((0L..11L).map { 700 + it * 2500 })!!, 1e-9)
        assertNull(breaths(listOf(0, 3000)))
        assertNull(breaths(listOf(5, 5, 5)))
    }

    @Test fun `how often a symptom came`() {
        fun one(id: Long, date: String, title: String = "Seizure", pet: Long = 1) = Entry(id, pet, Kind.SYMPTOM, day(date), title = title)
        val library = Library(entries = listOf(one(1, "2026-12-01"), one(2, "2026-12-24", "seizure"), one(3, "2026-01-01"), one(4, "2025-12-31"), one(5, "2026-12-02", "Itching"), one(6, "2026-12-02", pet = 2)))
        val often = library.often(library.entries[0], day("2026-12-25"))
        assertEquals(12, often.size)
        assertEquals(listOf(1, 2), listOf(often.first().second, often.last().second))
        assertEquals(3, often.sumOf { it.second })
        assertEquals(0, library.often(one(7, "2026-12-01", ""), day("2026-12-25")).sumOf { it.second })
    }

    @Test fun `the next heat, if there is something to go by`() {
        val dog = Pet(id = 1, name = "Luna", species = Species.DOG, sex = Sex.FEMALE)
        fun next(vararg days: String, pet: Pet = dog, today: String = "2026-12-25") =
            Library(pets = listOf(pet), entries = days.mapIndexed { i, date -> Entry(i + 1L, 1, Kind.HEAT, day(date)) }).nextHeat(pet, day(today))
        assertEquals(day("2027-04-19"), next("2026-10-01", "2026-03-15"))
        assertNull(next("2026-10-01"))
        // written down twice, or once not at all
        assertEquals(day("2027-04-22"), next("2026-10-01", "2026-10-04", "2026-03-15"))
        assertNull(next("2026-10-01", "2024-10-01"))
        assertNull(next("2025-03-15", "2025-10-01"))
        for (other in listOf(dog.copy(neutered = true), dog.copy(sex = Sex.MALE), dog.copy(species = Species.CAT), dog.copy(away = true))) assertNull(next("2026-10-01", "2026-03-15", pet = other))
    }

    @Test fun `overdue only after its time, or after the whole day`() {
        assertTrue(plan("2026-12-25", "08:00").overdue(at("2026-12-25T08:01")))
        assertFalse(plan("2026-12-25", "08:00").overdue(at("2026-12-25T07:59")))
        assertFalse(plan("2026-12-25").overdue(at("2026-12-25T23:00")))
        assertTrue(plan("2026-12-25").overdue(at("2026-12-26T00:01")))
        assertFalse(plan("2026-12-20").copy(paused = true).overdue(at("2026-12-25T08:00")))
    }

    @Test fun `days for the calendar`() {
        assertEquals(listOf(day("2027-01-04"), day("2027-01-11")), plan("2026-12-28", unit = Every.WEEK).days(day("2027-01-01"), day("2027-01-15")))
        assertEquals(listOf(day("2026-12-28")), plan("2026-12-28", every = 0).days(day("2026-12-01"), day("2027-01-15")))
        assertEquals(emptyList<LocalDate>(), plan("2026-12-28").copy(done = true).days(day("2026-12-01"), day("2027-01-15")))
    }

    @Test fun `how often, in words`() {
        assertEquals("Every day at 08:00", plan("2026-12-25", "08:00").rhythm())
        assertEquals("Every 6 weeks", plan("2026-12-25", every = 6, unit = Every.WEEK).rhythm())
        assertEquals("Once at 10:30", plan("2026-12-25", "10:30", every = 0).rhythm())
    }

    // ---- reminders ----

    private val mimi = Pet(id = 1, name = "Mimi", species = Species.CAT)

    @Test fun `an appointment is told the day before and two hours before`() {
        val visit = Plan(id = 7, petId = 1, kind = Kind.VET, due = day("2026-12-30"), dueTime = clock("10:30"), before = usualReminders(Kind.VET), vetId = 3)
        val library = Library(pets = listOf(mimi), plans = listOf(visit), vets = listOf(Vet(3, "Dr. Huber")))
        val all = library.moments(nine, true, at("2026-12-25T12:00"))
        assertEquals(listOf(at("2026-12-29T10:30"), at("2026-12-30T08:30")), all.take(2).map { it.at })
        assertEquals("Mimi: Vet appointment", all[0].title)
        assertEquals("Tomorrow at 10:30  ·  Dr. Huber", all[0].text)
        assertEquals("Today at 10:30  ·  Dr. Huber", all[1].text)
        // forgotten: once more on the next days
        assertEquals("Still open: Yesterday at 10:30  ·  Dr. Huber", all[2].text)
        assertEquals(5, all.size)
    }

    @Test fun `without a time it is told at the usual hour, and never for a pet that is gone`() {
        val nails = Plan(id = 8, petId = 1, kind = Kind.CARE, title = "Nails", due = day("2026-12-26"))
        assertEquals(at("2026-12-26T09:00"), Library(pets = listOf(mimi), plans = listOf(nails)).moments(nine, true, at("2026-12-25T12:00")).first().at)
        assertTrue(Library(pets = listOf(mimi.copy(died = day("2026-12-01"))), plans = listOf(nails)).moments(nine, true, at("2026-12-25T12:00")).isEmpty())
        assertTrue(Library(pets = listOf(mimi), plans = listOf(nails.copy(before = emptyList()))).moments(nine, true, at("2026-12-25T12:00")).isEmpty())
    }

    @Test fun `every hour until it is done, but not into the night`() {
        val plan = plan("2026-12-25", "21:00").copy(nag = true)
        assertEquals(listOf(at("2026-12-25T21:00"), at("2026-12-25T22:00"), at("2026-12-25T23:00")), plan.moments(nine).filter { it.toLocalDate() == day("2026-12-25") })
    }

    @Test fun `the tablet of this evening is told, also if nobody has ticked off the one of this morning`() {
        val plan = plan("2026-12-25", "08:00").copy(times = listOf(clock("08:00"), clock("20:00")))
        val library = Library(pets = listOf(mimi), plans = listOf(plan))
        val all = library.moments(nine, true, at("2026-12-25T07:00"))
        assertEquals(listOf("2026-12-25T08:00", "2026-12-25T20:00", "2026-12-26T08:00", "2026-12-26T20:00").map(::at), all.take(4).map { it.at })
        assertEquals("Today at 08:00", all[0].text)
        assertEquals("Today at 20:00  ·  open since today at 08:00", all[1].text)
        assertEquals("Today at 08:00  ·  open since yesterday at 08:00", all[2].text)
        assertEquals(listOf(false, true, true), all.take(3).map { it.ahead })
        assertEquals(9, all.size)
        // and it does not fall silent after some days
        assertEquals(at("2027-02-01T20:00"), library.moments(nine, true, at("2027-02-01T12:00")).first().at)
        // but it ends when the treatment does
        val short = library.copy(plans = listOf(plan.copy(last = day("2026-12-26"))))
        assertEquals(at("2026-12-29T09:00"), short.moments(nine, true, at("2026-12-25T07:00")).last().at)
        assertTrue(short.moments(nine, true, at("2026-12-29T09:00")).isEmpty())
    }

    @Test fun `one that comes every week is told on the days after, until the next one`() {
        val library = Library(pets = listOf(mimi), plans = listOf(plan("2026-12-21", every = 2)))
        assertEquals(listOf("2026-12-21T09:00", "2026-12-22T09:00", "2026-12-23T09:00", "2026-12-24T09:00").map(::at), library.moments(nine, true, at("2026-12-20T12:00")).take(4).map { it.at })
        // when the next one is due depends on when this one is done
        val nails = plan("2026-12-21", every = 6, unit = Every.WEEK).copy(fromDone = true)
        assertEquals(4, Library(pets = listOf(mimi), plans = listOf(nails)).moments(nine, true, at("2026-12-20T12:00")).size)
    }

    @Test fun `a turn is found by its name as long as it is not over`() {
        val plan = plan("2026-12-25", "08:00").copy(times = listOf(clock("08:00"), clock("20:00")))
        assertEquals(plan, plan.at("2026-12-25 08:00"))
        assertEquals(day("2026-12-27") to clock("20:00"), plan.at("2026-12-27 20:00")!!.let { it.due to it.dueTime })
        assertNull(plan.at("2026-12-24 20:00"))
        assertNull(plan.at("2026-12-27 21:00"))
        assertEquals(day("2026-12-28") to clock("08:00"), plan.current(at("2026-12-28T12:00")).let { it.due to it.dueTime })
        assertEquals(plan, plan.current(at("2026-12-20T12:00")))
    }

    @Test fun `birthdays and food are told as well`() {
        val pet = mimi.copy(birthday = day("2020-12-27"))
        val food = Food(id = 5, name = "Crunchies", stock = 1000.0, stockDay = day("2026-12-25"), warn = 5)
        val library = Library(pets = listOf(pet), foods = listOf(food), diets = listOf(Diet(1, 1, 5, perDay = 100.0, since = day("2026-12-01"))))
        val all = library.moments(nine, true, at("2026-12-25T12:00"))
        assertEquals("Mimi turns 6", all.first { it.tag.startsWith("birthday") }.title)
        // enough for ten days: 25 Dec to 3 Jan
        assertEquals(at("2026-12-30T09:00"), all.first { it.tag.startsWith("food") }.at)
        assertTrue(library.moments(nine, false, at("2026-12-25T12:00")).none { it.tag.startsWith("birthday") })
        // on the day itself, after the hour: next year
        assertEquals(at("2027-12-27T09:00"), library.moments(nine, true, at("2026-12-27T10:00")).first { it.tag.startsWith("birthday") }.at)
    }

    // ---- weights ----

    @Test fun `weights in their unit`() {
        assertEquals("4,35 kg", weight(4350.0, locale = german))
        assertEquals("820 g", weight(820.0, locale = german))
        assertEquals("9.59 lb", weight(4350.0, imperial = true, locale = Locale.US))
        assertEquals("1.1 oz", weight(30.0, imperial = true, locale = Locale.US))
        assertEquals("+120 g", weightChange(120.0, locale = german))
        assertEquals("−1,2 kg", weightChange(-1200.0, locale = german))
        assertEquals("±0 g", weightChange(0.0, locale = german))
        // a budgie
        assertEquals("34,6 g", weight(34.6, locale = german))
        assertEquals("+0,4 g", weightChange(0.4, locale = german))
        assertEquals("±0 oz", weightChange(1.0, imperial = true, locale = Locale.US))
    }

    private fun weights(vararg all: Pair<String, Double>) = all.mapIndexed { i, (date, grams) -> Entry(id = i + 1L, petId = 1, kind = Kind.WEIGHT, date = day(date), value = grams) }

    @Test fun `a falling weight is noticed`() {
        val today = day("2026-12-25")
        fun concern(pet: Pet, vararg all: Pair<String, Double>) = Library(pets = listOf(pet), entries = weights(*all)).trend(pet, today)?.concern
        assertNull(concern(mimi, "2026-12-01" to 4000.0, "2026-12-24" to 3900.0))
        assertTrue(concern(mimi, "2026-12-01" to 4000.0, "2026-12-24" to 3680.0)!!.startsWith("Lost 8 % since 1 Dec 2026"))
        // slowly, over three months
        assertTrue(concern(mimi, "2026-09-20" to 4000.0, "2026-11-01" to 3800.0, "2026-12-24" to 3590.0)!!.startsWith("Lost"))
        // very slowly, but it goes on
        assertTrue(concern(mimi, "2026-01-10" to 4000.0, "2026-04-10" to 3950.0, "2026-08-01" to 3800.0, "2026-10-20" to 3700.0, "2026-11-20" to 3640.0, "2026-12-20" to 3640.0)!!.startsWith("Lost 9 % since 10 Jan 2026"))
        // it was lighter once, and has stayed as it is since
        assertNull(concern(mimi, "2026-01-10" to 4000.0, "2026-04-10" to 3650.0, "2026-08-01" to 3660.0, "2026-10-20" to 3650.0, "2026-11-20" to 3660.0, "2026-12-20" to 3640.0))
        // one that did not hold still in between was not heavier, but one that had grown was
        assertNull(concern(mimi, "2026-11-20" to 4000.0, "2026-12-01" to 4400.0, "2026-12-24" to 3990.0))
        assertTrue(concern(mimi, "2020-05-01" to 3700.0, "2026-12-01" to 4000.0, "2026-12-24" to 3690.0)!!.startsWith("Lost 8 %"))
        // it shall lose weight
        val fat = mimi.copy(weightMin = 4000.0, weightMax = 5000.0)
        assertEquals("Above its target weight", concern(fat, "2026-12-01" to 6000.0, "2026-12-24" to 5500.0))
        assertNull(concern(fat, "2026-12-01" to 5500.0, "2026-12-24" to 4900.0))
        assertEquals("Below its target weight", concern(fat, "2026-12-24" to 3900.0))
        // that it was too heavy once does not hide that it is ill now
        assertTrue(concern(fat, "2020-12-01" to 5500.0, "2026-12-01" to 4800.0, "2026-12-24" to 4400.0)!!.startsWith("Lost 8 %"))
        // an old one says nothing about today
        assertNull(concern(mimi, "2025-12-01" to 4000.0, "2025-12-24" to 3700.0))
        assertNull(Library(pets = listOf(mimi)).trend(mimi, today))
    }

    // ---- food ----

    @Test fun `several pets eat from one package`() {
        val today = day("2026-12-25")
        val food = Food(id = 5, name = "Crunchies", pack = 2000.0, stock = 1000.0, stockDay = day("2026-12-20"))
        val library = Library(
            pets = listOf(mimi, mimi.copy(id = 2, name = "Rex"), mimi.copy(id = 3, away = true)), foods = listOf(food),
            diets = listOf(Diet(1, 1, 5, perDay = 60.0, since = day("2026-01-01")), Diet(2, 2, 5, perDay = 40.0, since = day("2026-01-01")), Diet(3, 3, 5, perDay = 500.0, since = day("2026-01-01"))),
        )
        assertEquals(100.0, library.perDay(food, today), 1e-9)
        assertEquals(500.0, library.left(food, today)!!, 1e-9)
        assertEquals(day("2026-12-30"), library.runsOut(food, today))
        assertEquals("500 g left  ·  runs out in 5 days" to true, library.stockLine(food, today))
        val new = library.refill(food, 2000.0, today)
        assertEquals(2500.0, new.stock!!, 1e-9)
        assertEquals(today, new.stockDay)
        assertNull(library.left(food.copy(stock = null), today))
        assertNull(library.runsOut(food.copy(id = 9), today))
    }

    @Test fun `another amount from some day on`() {
        val food = Food(id = 5, stock = 1000.0, stockDay = day("2026-12-01"))
        val library = Library(pets = listOf(mimi), foods = listOf(food), diets = listOf(Diet(1, 1, 5, perDay = 50.0, since = day("2026-11-01"), until = day("2026-12-10")), Diet(2, 1, 5, perDay = 100.0, since = day("2026-12-11"))))
        assertEquals(1000 - 10 * 50 - 2 * 100.0, library.left(food, day("2026-12-13"))!!, 1e-9)
    }

    @Test fun `kilocalories only if every food has them`() {
        val library = Library(
            foods = listOf(Food(1, kcal = 400.0), Food(2, kcal = 100.0), Food(3)),
            diets = listOf(Diet(1, 1, 1, perDay = 50.0), Diet(2, 1, 2, perDay = 100.0), Diet(3, 2, 3, perDay = 10.0)),
        )
        assertEquals(300, library.kcalPerDay(1, day("2026-12-25")))
        assertNull(library.kcalPerDay(2, day("2026-12-25")))
    }

    // ---- words and numbers ----

    @Test fun `numbers are read with comma and point`() {
        assertEquals(4.35, readNumber("4,35")!!, 1e-9)
        assertEquals(4.35, readNumber(" 4.35 ")!!, 1e-9)
        assertEquals(0.5, readNumber(".5")!!, 1e-9)
        for (wrong in listOf("", "a", "-3", "1,2,3", "1e5", "NaN", "12345678")) assertNull(wrong, readNumber(wrong))
        assertEquals("4,35", number(4.35, 2, german))
        assertEquals("4", number(4.0, 2, german))
    }

    @Test fun `money is read as it is written`() {
        for ((text, cents) in mapOf("85" to 8500L, "12,5" to 1250L, "12.50" to 1250L, "1.250,50" to 125050L, "1,250.50" to 125050L, "1.250" to 125000L, "1'250.50" to 125050L, "85 €" to 8500L, ",5" to 50L, "1.250.000" to 125000000L)) {
            assertEquals(text, cents, readMoney(text, "EUR"))
        }
        for (wrong in listOf("", "abc", "12-", "-5")) assertNull(wrong, readMoney(wrong, "EUR"))
        assertEquals(1250L, readMoney("1250", "JPY"))
        assertEquals("1.250,50 €", money(125050, "EUR", german))
        // what the field shows is read again as the same
        for (cents in listOf(1L, 50L, 1250L, 100000L, 123456789L)) assertEquals(cents, readMoney(moneyField(cents, "EUR", german), "EUR"))
    }

    @Test fun `money with three digits after the point`() {
        for (cents in listOf(5L, 1250L, 85000L, 1234567L)) assertEquals(cents, readMoney(moneyField(cents, "KWD", german), "KWD"))
        assertEquals(1250L, readMoney("1.250", "KWD"))
        assertEquals("with euros they are thousands", 125000L, readMoney("1.250", "EUR"))
    }

    @Test fun `an axis leaves out the cents, but no thousands`() {
        assertEquals("1.000 €", moneyShort(100000, "EUR", german))
        assertEquals("2.000.000 €", moneyShort(200000000, "EUR", german))
        assertEquals("0 €", moneyShort(0, "EUR", german))
        assertEquals("0,50 €", moneyShort(50, "EUR", german))
    }

    @Test fun `what a phone shows in other digits can be read again`() {
        val egypt = Locale.forLanguageTag("ar-EG-u-nu-arab")
        assertEquals("٤٫٣٥", number(4.35, 2, egypt))
        assertEquals(4.35, readNumber("٤٫٣٥")!!, 1e-9)
        for (cents in listOf(1250L, 100000L)) assertEquals(cents, readMoney(moneyField(cents, "EUR", egypt), "EUR"))
    }

    @Test fun `days near and far`() {
        val today = day("2026-12-25")
        assertEquals("Tomorrow", day("2026-12-26").near(today))
        assertEquals("Mon 4 Jan", day("2027-01-04").near(today))
        assertEquals("25 Jun 2027", day("2027-06-25").near(today))
        assertEquals("in 3 days", day("2026-12-28").away(today))
        assertEquals("3 weeks ago", day("2026-12-04").away(today))
        assertEquals("in 5 months", day("2027-06-10").away(today))
        assertEquals("2 years ago", day("2024-12-01").away(today))
    }

    @Test fun `search finds words without accents and in any order`() {
        val library = Library(
            pets = listOf(mimi, Pet(id = 2, name = "León")),
            entries = listOf(Entry(1, 1, Kind.VET, day("2026-12-01"), title = "Check-up", diagnosis = "Zahnstein"), Entry(2, 2, Kind.SYMPTOM, day("2026-11-01"), title = "Limping", note = "left paw")),
        )
        val index = SearchIndex(library)
        assertEquals(listOf(2L), index.find("leon paw").entries.map { it.id })
        assertEquals(listOf(1L), index.find("zahn december").entries.map { it.id })
        assertEquals(2, index.find("  ").entries.size)
        assertTrue(index.find("nothing").nothing)
        // a weight as it is shown
        val weighed = Library(pets = listOf(mimi), entries = listOf(Entry(1, 1, Kind.WEIGHT, day("2026-12-01"), value = 4535.9237)))
        assertEquals(1, SearchIndex(weighed, imperial = true).find("10 lb").entries.size)
        assertEquals(0, SearchIndex(weighed).find("10 lb").entries.size)
    }

    @Test fun `search finds more than entries`() {
        val library = Library(
            pets = listOf(mimi.copy(chip = "040098100123456")), plans = listOf(Plan(1, 1, Kind.CARE, "Nails"), Plan(2, 1, Kind.CARE, "Nails long ago", done = true)),
            vets = listOf(Vet(1, "Dr. Huber", phone = "+43 1 555 0123")), foods = listOf(Food(1, "Crunchies", "Miez")),
        )
        val index = SearchIndex(library)
        assertEquals(listOf("Mimi"), index.find("0400981").pets.map { it.name })
        assertEquals(listOf(1L), index.find("nails").plans.map { it.id })
        assertEquals(listOf(1L), index.find("nails mimi").plans.map { it.id })
        assertEquals("Dr. Huber", index.find("5550123").vets.single().name)
        assertEquals("Crunchies", index.find("miez").foods.single().name)
    }

    @Test fun `questions are found, and named when it is time for the vet`() {
        val visit = Plan(id = 7, petId = 1, kind = Kind.VET, due = day("2026-12-30"), dueTime = clock("10:30"), before = listOf(120))
        val questions = listOf(
            VetQuestion(1, 1, "Why does she sneeze?", noted = day("2026-12-20")), VetQuestion(2, 1, "Which food?", "The dry one", day("2026-12-01"), day("2026-12-02")), VetQuestion(3, 2, "Another pet", noted = day("2026-12-01")),
        )
        val library = Library(pets = listOf(mimi), plans = listOf(visit, visit.copy(id = 8, kind = Kind.CARE)), questions = questions)
        val told = library.moments(nine, false, at("2026-12-30T07:00"))
        assertEquals("Today at 10:30  ·  1 question to ask", told.first { it.planId == 7L }.text)
        assertEquals("Today at 10:30", told.first { it.planId == 8L }.text)
        assertEquals(listOf(false, true, false), listOf(library.vetToday(1, day("2026-12-29")), library.vetToday(1, day("2026-12-30")), library.vetToday(2, day("2026-12-30"))))
        assertEquals(listOf(2L), SearchIndex(library).find("dry food").questions.map { it.id })
        // a visit of long ago is not asked what came to mind later; one of that day takes what was answered already
        fun of(date: String, kind: Kind = Kind.VET) = library.questionsFor(Entry(kind = kind, date = day(date)), listOf(1L)).map { it.id }
        assertEquals(listOf(emptyList(), listOf(2L), listOf(1L), emptyList()), listOf(of("2026-12-01"), of("2026-12-02"), of("2026-12-25"), of("2026-12-25", Kind.NOTE)))
    }

    @Test fun `expenses by month and kind`() {
        val entries = listOf(
            Entry(1, 1, Kind.VET, day("2026-01-10"), cost = 8000), Entry(2, 2, Kind.PURCHASE, day("2026-01-31"), cost = 2000), Entry(3, 1, Kind.VET, day("2026-03-01"), cost = 500), Entry(4, 1, Kind.VET, day("2025-12-31"), cost = 999),
        )
        val all = costs(entries, day("2026-01-01"), day("2026-12-31"))
        assertEquals(10500, all.total)
        assertEquals(listOf(Kind.VET to 8500L, Kind.PURCHASE to 2000L), all.kinds)
        assertEquals(12, all.months.size)
        assertEquals(listOf(10000L, 0L, 500L), all.months.take(3).map { it.second })
    }

    @Test fun `what a year costs a month, and what it cost the year before`() {
        fun paid(vararg some: Pair<String, Long>) = some.map { (on, sum) -> Entry(petId = 1, kind = Kind.VET, date = day(on), cost = sum) }
        val some = paid("2025-01-10" to 6000L, "2025-06-30" to 4000L, "2025-07-01" to 2000L, "2026-02-01" to 9000L, "2026-06-30" to 3000L, "2026-09-01" to 7777L)
        // this year up to today: what is still to come does not count
        val now = pace(some, 2026, day("2026-06-30"))
        assertEquals((12000 * (365.25 / 12) / 181).roundToLong(), now.monthly)
        assertEquals(10000L, now.before)
        val whole = pace(some, 2025, day("2026-06-30"))
        assertEquals((12000 * (365.25 / 12) / 365).roundToLong(), whole.monthly)
        assertNull(whole.before)
        // written down from November on: the months before that were not free
        assertEquals((6100 * (365.25 / 12) / 61).roundToLong(), pace(paid("2025-11-20" to 6100L), 2025, day("2026-06-30")).monthly)
        assertNull(pace(paid("2026-06-02" to 500L), 2026, day("2026-06-30")).monthly)
        assertNull(pace(emptyList(), 2026, day("2026-06-30")).monthly)
        // the last day of February has none in the year before
        assertEquals(700L, pace(paid("2027-02-28" to 700L), 2028, day("2028-02-29")).before)
    }

    @Test fun `a table that no spreadsheet mistakes for a formula`() {
        val library = Library(pets = listOf(mimi), entries = listOf(Entry(1, 1, Kind.WEIGHT, day("2026-12-01"), value = 4350.0, note = "He said \"fine\",\nthen left"), Entry(2, 1, Kind.VET, day("2026-12-02"), title = "=1+1", cost = 1250)))
        val lines = library.csv("EUR")
        assertTrue(lines.startsWith("\uFEFFdate,time,pet,kind"))
        assertTrue(lines.contains("2026-12-01,,Mimi,Weight,,4350,g"))
        assertTrue(lines.contains("\"He said \"\"fine\"\",\nthen left\""))
        assertTrue(lines.contains("'=1+1"))
        assertTrue(lines.contains("12.50,EUR"))
    }

    @Test fun `axes have round numbers and hold everything`() {
        for ((low, high) in listOf(3900.0 to 4350.0, 4000.0 to 4000.0, 0.0 to 0.0, 0.2 to 0.21, 12.0 to 98000.0)) {
            val scale = scale(low, high)
            assertTrue("$low $high $scale", scale.from <= low && scale.to >= high && scale.to > scale.from)
            assertTrue(scale.ticks.size in 2..8)
        }
        assertEquals(0.0, scale(0.0, 85.0, zero = true).from, 0.0)
    }

    @Test fun `the circle never leaves the picture, whatever the fingers do`() {
        val today = day("2026-12-25")
        val random = kotlin.random.Random(7)
        for ((width, height) in listOf(1600 to 900, 900 to 1600, 500 to 500, 3 to 1600)) {
            var cut = Cut.of(width, height)
            repeat(2000) {
                cut = cut.moved(random.nextFloat() * 400 - 200, random.nextFloat() * 400 - 200, 0.5f + random.nextFloat() * 1.5f, width, height)
                assertTrue("$cut in $width x $height", cut.x >= 0 && cut.y >= 0 && cut.x + cut.size <= width + 0.01f && cut.y + cut.size <= height + 0.01f && cut.size >= 1f)
            }
        }
        // enlarging keeps what is in the middle there
        val before = Cut.of(1000, 1000)
        val after = before.moved(0f, 0f, 2f, 1000, 1000)
        assertEquals(before.x + before.size / 2, after.x + after.size / 2, 0.01f)
        assertEquals(500f, after.size, 0.01f)
        // the picture goes along with the finger, so the circle goes the other way
        assertEquals(after.x - 50, after.moved(50f, 0f, 1f, 1000, 1000).x, 0.01f)
    }

    @Test fun `no two pages have the same key, also after the phone has ended the app`() {
        val nav = Nav()
        repeat(4) { nav.go(Page.Setup); nav.back() }
        nav.go(Page.Setup)
        nav.go(Page.About)
        val saved = Json.encodeToString(nav.spots)
        val again = Nav(Json.decodeFromString<List<Spot>>(saved))
        for (i in 1..20) again.go(Page.OneEntry(i.toLong()))
        assertEquals(again.spots.size, again.spots.map { it.key }.toSet().size)
    }

    @Test fun `an enlarged picture never gets lost, whatever the fingers do`() {
        val random = kotlin.random.Random(7)
        val zoom = Lens(6f).apply { frame = Area(1000f, 2000f); content = Area(1000f, 500f) }
        repeat(5000) {
            zoom.by(Offset(random.nextFloat() * 1000 - 500, random.nextFloat() * 2000 - 1000), 0.6f + random.nextFloat() * 0.9f, Offset(random.nextFloat() * 800 - 400, random.nextFloat() * 800 - 400))
            assertTrue(zoom.scale in 1f..6f)
            // no empty stripe where there is something to see, and in the middle if it is smaller than the frame
            assertTrue(abs(zoom.offset.x) <= 1000 * (zoom.scale - 1) / 2 + 0.01f)
            assertTrue(abs(zoom.offset.y) <= maxOf(0f, 500 * zoom.scale - 2000) / 2 + 0.01f)
        }
        // what lies between the fingers stays there
        zoom.reset()
        zoom.by(Offset(100f, 0f), 2f, Offset.Zero)
        assertEquals(-100f, zoom.offset.x, 0.01f)
    }

    @Test fun `every movement begins at its beginning and never goes back`() {
        for (way in listOf(Motion.rest, Motion.settle)) {
            val steps = (0..20).map { way.transform(it / 20f) }
            assertEquals(0f, steps.first(), 0.001f)
            assertEquals(1f, steps.last(), 0.001f)
            assertEquals(steps.sorted(), steps)
        }
    }

    // ---- choosing days ----

    @Test fun `a month begins with the week it begins in`() {
        val monday = Month(day("2026-12-25"))
        assertEquals(listOf(day("2026-12-01"), day("2026-11-30"), day("2027-01-03")), listOf(monday.first, monday.start, monday.end))
        // the 31st is a Monday
        assertEquals(6, Month(day("2026-08-01")).weeks)
        // four weeks would do
        assertEquals(5, Month(day("2027-02-01")).weeks)
        for (n in 0L..500L) Month(day("2000-01-01").plusMonths(n)).run {
            assertEquals("a Monday", 0, start.dayOfWeek.ordinal)
            assertTrue("$start $end", start <= first && end >= first.plusMonths(1).minusDays(1))
        }
        assertTrue(day("2026-12-31") in monday && day("2027-01-01") !in monday && day("2025-12-31") !in monday)
    }

    @Test fun `only days that make sense can be chosen`() {
        val today = day("2026-12-25")
        val any = Choice(null, null, today)
        assertEquals(1970..2056, any.years)
        assertTrue(day("1970-01-01") in any && day("2056-12-31") in any && day("2057-01-01") !in any)
        assertFalse(any.month(day("1969-12-01")))
        val some = Choice(day("2026-11-30"), day("2027-01-01"), today)
        assertEquals(2026..2027, some.years)
        assertTrue(some.month(day("2026-11-01")) && some.month(day("2027-01-31")))
        assertFalse(some.month(day("2026-10-31")) || some.month(day("2027-02-01")))
        assertEquals(day("2026-11-30"), some.nearest(day("2020-01-01")))
        assertEquals(day("2027-01-01"), some.nearest(day("2030-01-01")))
        assertEquals(today, some.nearest(today))
        // somebody has set the clock back: nothing to choose, but nothing breaks either
        val none = Choice(day("2027-05-01"), today, today)
        assertEquals(2027..2027, none.years)
        assertFalse(today in none)
        none.nearest(today)
    }

    // ---- names of backups ----

    @Test fun `old backups go, but not all of them`() {
        val now = at("2026-12-25T04:00")
        val daily = (0L..60L).map { Names.make("7f3a", now.minusDays(it), false) }
        val other = Names.make("aaaa", now.minusDays(50), true)
        val gone = Names.outdated(daily + other + "photo.zip" + "noteket.zip", "7f3a", 5, now)
        val left = daily - gone.toSet()
        // the newest five, and the last ones of November and October
        assertEquals(daily.take(5) + Names.make("7f3a", at("2026-11-30T04:00"), false) + Names.make("7f3a", at("2026-10-31T04:00"), false), left)
        assertFalse(other in gone)
        assertTrue(Names.outdated(daily.take(3), "7f3a", 5, now).isEmpty())
        assertEquals(2, daily.take(3).size - Names.outdated(daily.take(3), "7f3a", 0, now).size + 1)
    }

    @Test fun `names are recognised, also those a phone has numbered`() {
        assertTrue(Names.isBackup("noteket-7f3a-2026-12-25-0453.zip"))
        assertTrue(Names.isBackup("noteket-7f3a-2026-12-25-0453 (1).noteket"))
        assertFalse(Names.isBackup("noteket-7f3a-2026-12-25-0453.zip.part"))
        assertNotNull(Names.at("noteket-7f3a-2026-12-25-0453.zip"))
        assertNull(Names.at("noteket-7f3a-2026-13-45-0453.zip"))
    }

    @Test fun `days and times are read as before, whatever they look like`() {
        for (text in listOf("2026-12-24", "0001-01-01", "2024-02-29", "9999-12-31", "+12345-01-01", "-0044-03-15")) assertEquals(LocalDate.parse(text), readDay(text))
        for (text in listOf("00:00", "08:30", "23:59", "08:30:15", "08:30:15.250")) assertEquals(LocalTime.parse(text), readClock(text))
        for (text in listOf("", "2025-02-29", "2026-13-01", "2026-1-011", "2026/12/24", "20x6-12-24", "٢٠٢٦-12-24")) assertThrows(IllegalArgumentException::class.java) { readDay(text) }
        for (text in listOf("", "24:00", "8:300", "08:6x")) assertThrows(IllegalArgumentException::class.java) { readClock(text) }
    }

    @Test fun `how long food will do is the same as counted day by day`() {
        val today = day("2026-12-25")
        val random = kotlin.random.Random(7)
        val pets = listOf(Pet(1, "Mimi"), Pet(2, "Rex"), Pet(3, "Lisl", died = today.minusDays(30)))
        repeat(300) {
            val food = Food(1, "Crunchies", stock = random.nextInt(0, 60_000) / 7.0, stockDay = today.minusDays(random.nextInt(-20, 400)))
            val diets = List(random.nextInt(0, 6)) { i ->
                val since = today.minusDays(random.nextInt(-100, 400))
                Diet(1L + i, random.nextLong(1, 4), random.nextLong(1, 3), random.nextInt(0, 1500) / 9.0, since = since, until = if (random.nextBoolean()) since.plusDays(random.nextInt(0, 300)) else null)
            }
            val library = Library(pets, foods = listOf(food), diets = diets)
            fun need(day: LocalDate) = diets.filter { it.foodId == 1L && it.petId != 3L && it.perDay!! > 0 && it.active(day) }.sumOf { it.perDay!! }
            var left = food.stock!!
            var at = food.stockDay!!
            while (at < today && left > 0) { left -= need(at); at = at.plusDays(1) }
            assertEquals(left.coerceAtLeast(0.0), library.left(food, today)!!, 0.0)
            left = food.stock!!
            at = food.stockDay!!
            var out: LocalDate? = null
            while (at < today.plusYears(2) && out == null) { val n = need(at); if (n > 0 && left < n - 1e-6) out = at; left -= n; at = at.plusDays(1) }
            assertEquals(out, library.runsOut(food, today))
        }
    }
}
