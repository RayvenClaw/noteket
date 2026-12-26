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

@RunWith(AndroidJUnit4::class)
class ReportTest {
    private val today = Example.now.toLocalDate()

    /** The PDF itself can only be written on a phone; its pages are the same. */
    private fun report(library: Library, pet: Pet, photo: Bitmap? = null): List<Bitmap> {
        val all = mutableListOf<Bitmap>()
        var open = 0
        drawReport(object : Pages {
            override fun start(number: Int): Sheet {
                assertEquals("one page after the other", 0, open++)
                assertEquals(all.size + 1, number)
                val page = Bitmap.createBitmap(WIDTH * 2, HEIGHT * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                all += page
                return CanvasSheet(Canvas(page).apply { scale(2f, 2f) })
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

    @Test fun `very long texts and very many entries end somewhere`() {
        val pet = Pet(1, "Very ".repeat(60), habits = "word ".repeat(6000), allergies = "everything ".repeat(60))
        val entries = (1L..900L).map { Entry(it, 1, if (it % 2 == 0L) Kind.WEIGHT else Kind.VET, LocalDate.of(2020, 1, 1).plusDays(it), title = "x", value = 4000.0 + it, note = if (it == 7L) "long ".repeat(9000) else "short") }
        assertTrue(report(Library(pets = listOf(pet), entries = entries), pet).size in 20..80)
        assertEquals(1, report(Library(pets = listOf(Pet(1, "Empty"))), Pet(1, "Empty")).size)
    }
}
