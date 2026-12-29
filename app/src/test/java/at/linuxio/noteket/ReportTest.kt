package at.linuxio.noteket

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.*
import at.linuxio.noteket.report.Part
import at.linuxio.noteket.report.CanvasSheet
import at.linuxio.noteket.report.HEIGHT
import at.linuxio.noteket.report.Pages
import at.linuxio.noteket.report.Sheet
import at.linuxio.noteket.report.WIDTH
import at.linuxio.noteket.report.drawReport
import java.io.File
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.toLocalDate
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import at.linuxio.noteket.report.Block
import at.linuxio.noteket.report.Ink

@RunWith(AndroidJUnit4::class)
class ReportTest {
    private val today = Example.now.toLocalDate()

    /** The PDF itself can only be written on a phone; its pages are the same. */
    private fun report(library: Library, pet: Pet, photo: Bitmap? = null, words: StringBuilder = StringBuilder()): List<Bitmap> {
        val all = mutableListOf<Bitmap>()
        var open = 0
        drawReport(object : Pages {
            override fun start(number: Int): Sheet {
                assertEquals("one page after the other", 0, open++)
                assertEquals(all.size + 1, number)
                val page = Bitmap.createBitmap(WIDTH * 2, HEIGHT * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                all += page
                return object : Sheet by CanvasSheet(Canvas(page).apply { scale(2f, 2f) }) {
                    private val paper = CanvasSheet(Canvas(page).apply { scale(2f, 2f) })
                    override fun draw(block: Block, x: Float, y: Float) { for (line in block.lines) words.append(line.text).append(' '); paper.draw(block, x, y) }
                    override fun write(text: String, x: Float, base: Float, ink: Ink) {
                        assertTrue("on the page: $base", base < HEIGHT)
                        words.append(text).append(' ')
                        paper.write(text, x, base, ink)
                    }
                }
            }
            override fun finish() { open-- }
        }, library, pet, Part.entries.toSet(), null, today, Settings(currency = "EUR", imperial = false), photo)
        assertEquals(0, open)
        return all
    }

    @Test fun `a report about each pet of the example`() = runBlocking {
        val app: App = ApplicationProvider.getApplicationContext()
        app.repo.load()
        Example.fill(app)
        val library = app.repo.now()
        for (pet in library.pets) {
            val pages = report(library, pet, pet.photo?.let { app.files.load(it, 320) })
            assertTrue(pages.size in 1..4)
            val folder = System.getProperty("screenshots").orEmpty().ifEmpty { continue }
            for ((i, page) in pages.withIndex()) File(folder, "80-report-${pet.name}-${i + 1}.png").apply { parentFile?.mkdirs() }.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun `questions stand in the report, with room for the answers`() {
        val pet = Pet(1, "Mimi")
        fun words(questions: List<VetQuestion>) = StringBuilder().also { report(Library(pets = listOf(pet), questions = questions), pet, words = it) }.toString()
        val open = VetQuestion(1, 1, "Why does she sneeze?", noted = today)
        val told = VetQuestion(2, 1, "Which food?", "The dry one", noted = today, answered = today)
        words(listOf(open, told, VetQuestion(3, 2, "Of somebody else", noted = today))).let {
            assertTrue(it, "Question Answer Why does she sneeze?" in it && "Which food? The dry one" in it)
            assertTrue(it, "Of somebody else" !in it)
        }
        assertTrue("Answer" !in words(emptyList()))
        // so much room that few fit on a page, and none is lost
        val many = (1L..40L).map { VetQuestion(it, 1, "Question$it", noted = today) }
        assertTrue(report(Library(pets = listOf(pet), questions = many), pet).size in 3..5)
        assertTrue(words(many).let { all -> many.all { it.text in all } })
    }

    @Test fun `very long texts and very many entries end somewhere`() {
        val pet = Pet(1, "Very ".repeat(60), habits = "word ".repeat(6000), allergies = "everything ".repeat(60))
        val entries = (1L..900L).map { Entry(it, 1, if (it % 2 == 0L) Kind.WEIGHT else Kind.VET, LocalDate.of(2020, 1, 1).plusDays(it), title = "x", value = 4000.0 + it, note = if (it == 7L) "long ".repeat(9000) else "short") }
        assertTrue(report(Library(pets = listOf(pet), entries = entries), pet).size in 20..80)
        assertEquals(1, report(Library(pets = listOf(Pet(1, "Empty"))), Pet(1, "Empty")).size)
    }

    @Test fun `nothing is left out of a report without a word`() {
        val pet = Pet(1, "Mimi")
        val note = (1..2500).joinToString(" ") { "word$it" }
        val visit = Entry(1, 1, Kind.VET, LocalDate.of(2026, 5, 1), title = "Operation", diagnosis = "short", note = note)
        val tablets = (2L..76L).map { Entry(it, 1, Kind.MEDICINE, LocalDate.of(2026, 1, 1).plusDays(it), title = "Tablet") }
        val words = StringBuilder()
        val pages = report(Library(pets = listOf(pet), entries = listOf(visit) + tablets), pet, words = words)
        val there = words.split(Regex("\\s+")).toSet()
        assertEquals(emptyList<String>(), note.split(' ').filter { it !in there })
        assertTrue("and 15 times before that" in words)
        val folder = System.getProperty("screenshots").orEmpty()
        if (folder.isNotEmpty()) for ((i, page) in pages.withIndex()) File(folder, "81-report-long-${i + 1}.png").apply { parentFile?.mkdirs() }.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
