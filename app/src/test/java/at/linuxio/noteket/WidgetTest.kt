package at.linuxio.noteket

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.remind.NextWidget
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetTest {
    @Test fun `the home screen shows what is due next`() = runBlocking {
        val app: App = ApplicationProvider.getApplicationContext()
        app.repo.load()
        Example.fill(app)
        val some = NextWidget.views(app, app.repo.now(), Example.now).apply(app, FrameLayout(app))
        fun text(of: Int) = some.findViewById<TextView>(of).text.toString()
        assertEquals("Mimi: Nails" to "Today", text(R.id.what1) to text(R.id.when1))
        assertEquals("Rex: Meloxicam" to "Today at 08:00", text(R.id.what2) to text(R.id.late2))
        assertEquals(View.GONE, some.findViewById<View>(R.id.nothing).visibility)

        val none = NextWidget.views(app, Library(), Example.now).apply(app, FrameLayout(app))
        assertEquals(View.VISIBLE, none.findViewById<View>(R.id.nothing).visibility)
        assertEquals(View.GONE, none.findViewById<View>(R.id.row1).visibility)
    }

    @Test fun `it is made anew when something is late, and at midnight`() {
        val day = LocalDate(2026, 12, 25)
        val plans = listOf(8, 20).map { Plan(id = it.toLong(), petId = 1, kind = Kind.MEDICINE, due = day, dueTime = LocalTime(it, 0)) }
        val library = Library(plans = plans)
        assertEquals(LocalDateTime(2026, 12, 25, 8, 1), NextWidget.stale(library, LocalDateTime(2026, 12, 25, 7, 0)))
        assertEquals(LocalDateTime(2026, 12, 25, 20, 1), NextWidget.stale(library, LocalDateTime(2026, 12, 25, 8, 1)))
        assertEquals(LocalDateTime(2026, 12, 26, 0, 0), NextWidget.stale(library, LocalDateTime(2026, 12, 25, 20, 1)))
    }
}
