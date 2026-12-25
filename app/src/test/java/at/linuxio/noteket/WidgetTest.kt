package at.linuxio.noteket

import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.remind.NextWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class WidgetTest {
    @Test fun `the home screen shows what is due next`() = runBlocking {
        val app: App = ApplicationProvider.getApplicationContext()
        app.repo.load()
        Example.fill(app)
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val id = manager.createWidget(NextWidget::class.java, R.layout.widget)
        fun text(of: Int) = manager.getViewFor(id).findViewById<TextView>(of).text.toString()

        NextWidget.refresh(app, app.repo.now(), Example.now)
        assertEquals("Mimi: Nails" to "Today", text(R.id.what1) to text(R.id.when1))
        assertEquals("Rex: Meloxicam" to "Today at 08:00", text(R.id.what2) to text(R.id.when2))
        assertEquals(View.GONE, manager.getViewFor(id).findViewById<View>(R.id.nothing).visibility)

        NextWidget.refresh(app, Library(), Example.now)
        assertEquals(View.VISIBLE, manager.getViewFor(id).findViewById<View>(R.id.nothing).visibility)
        assertEquals(View.GONE, manager.getViewFor(id).findViewById<View>(R.id.row1).visibility)
    }
}
