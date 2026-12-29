package at.linuxio.noteket

import org.junit.Assert.assertTrue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.*
import at.linuxio.noteket.logic.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.system.measureNanoTime
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Many years with several pets. It prints how long things take; on a phone it is five to ten times as much. */
@RunWith(AndroidJUnit4::class)
class BigTest {
    private val now = LocalDateTime.of(2026, 12, 25, 14, 0)
    private val today = now.toLocalDate()

    private fun big(): Library {
        val pets = (1L..6L).map { Pet(it, "Pet $it", Species.CAT, birthday = today.minusYears(it)) }
        val entries = (1L..15000L).map {
            val kind = Kind.entries[(it % Kind.entries.size).toInt()]
            Entry(it, 1 + it % 6, kind, today.minusDays(it / 4), LocalTime.of(8, 0), "Title ${it % 50}", "Some words about what happened on this day, number $it", value = 4000.0 + it % 300, cost = it % 900)
        }
        val attachments = (1L..4000L).map { Attachment(it, Owner.ENTRY, it * 3, "%08x-0000-4000-8000-000000000000.jpg".format(it), size = 1000) }
        val plans = (1L..120L).map { Plan(it, 1 + it % 6, Kind.CARE, "Plan $it", due = today.plusDays(it % 40 - 5), anchor = today, every = 1, unit = Every.WEEK) }
        return Library(pets, entries, plans, attachments = attachments)
    }

    private fun time(name: String, times: Int = 5, work: () -> Unit) {
        work()
        val best = (1..times).minOf { measureNanoTime(work) } / 1e6
        println("BIG %-34s %8.2f ms".format(name, best))
    }

    @Test fun `how long things take`() = runBlocking {
        val library = big()
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), Db::class.java).allowMainThreadQueries().build()
        runBlocking { db.tables().replace(library) }
        time("read all tables") { runBlocking { db.tables().library() } }
        val known = db.tables().library().ready()
        time("read after a plan has changed") { runBlocking { db.tables().library(known, setOf(Table.PLANS)).like(known).ready() } }
        time("read after an entry has changed") { runBlocking { db.tables().library(known, setOf(Table.ENTRIES), setOf(7000L)).like(known).ready() } }
        val foods = Library(library.pets, foods = (1L..8L).map { Food(it, "Food $it", stock = 90_000.0, stockDay = today.minusDays(200)) }, diets = (1L..24L).map { Diet(it, 1 + it % 6, 1 + it % 8, 40.0, since = today.minusDays(300)) })
        time("how long 8 foods will do") { for (food in foods.foods) foods.stockLine(food, today) }
        time("make the search index") { SearchIndex(library) }
        val index = SearchIndex(library)
        val more = library.copy(entries = listOf(Entry(20_000, 1, Kind.NOTE, today, title = "New")) + library.entries)
        time("search index after an entry was added") { SearchIndex(more, false, index) }
        time("search index when nothing has changed") { SearchIndex(library, false, index) }
        time("search for a word with a slip") { index.find("hapenned") }
        time("search typing 8 letters") { for (i in 1..8) index.find("happened".take(i)) }
        time("40 rows: their files") { for (e in library.entries.take(40)) library.files(Owner.ENTRY, e.id) }
        time("trend of 6 pets") { for (p in library.pets) library.trend(p, today) }
        time("moments") { library.moments(LocalTime.of(9, 0), true, now) }
        time("group by month") { library.entries.groupBy { it.date.month() } }
        time("suggestions") { library.suggestions(Kind.CARE, Species.CAT, 1, today) }
        time("costs of a year") { costs(library.entries, today.minusYears(1), today) }
        // what a change leaves alone stays the same list, so that nobody has to compare or group 15,000 entries again
        val old = db.tables().library()
        val read = db.tables().library()
        val like = read.like(old)
        assertTrue(like == old && like.entries === old.entries && like.attachments === old.attachments)
        val moved = read.copy(plans = read.plans.drop(1)).like(old)
        assertTrue(moved != old && moved.entries === old.entries && moved.plans !== old.plans)
        time("compare with the state before") { read.like(old) }
        db.close()
    }
}
