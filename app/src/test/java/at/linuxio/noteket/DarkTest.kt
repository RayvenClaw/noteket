package at.linuxio.noteket

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.remind.NextWidget
import at.linuxio.noteket.ui.Look
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What the phone draws around the pages is as dark as they are. */
@RunWith(AndroidJUnit4::class)
class DarkTest {
    private val app: App = ApplicationProvider.getApplicationContext()

    @After fun back() = app.store.settings { Settings(currency = "EUR", imperial = false) }

    private fun choose(theme: Theme) = app.store.settings { it.copy(theme = theme) }

    /** The ground behind the pages, and whether the signs in the bars above and below are light ones. */
    private fun Window.seen(): Pair<Color, Boolean> {
        val bars = WindowCompat.getInsetsController(this, decorView)
        assertEquals(bars.isAppearanceLightStatusBars, bars.isAppearanceLightNavigationBars)
        return Color((decorView.background as ColorDrawable).color) to !bars.isAppearanceLightStatusBars
    }

    private fun ActivityScenario<MainActivity>.sees(dark: Boolean) {
        ShadowLooper.idleMainLooper()
        onActivity { assertEquals(Look(dark, 0).bg to dark, it.window.seen()) }
    }

    private fun Context.at(night: Boolean): Context = createConfigurationContext(
        Configuration(resources.configuration).apply { uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO },
    )

    @Test fun `the window is as dark as was chosen, whatever the phone is`() {
        choose(Theme.DARK)
        ActivityScenario.launch(MainActivity::class.java).use {
            it.sees(dark = true)
            choose(Theme.LIGHT)
            it.sees(dark = false)
        }
        RuntimeEnvironment.setQualifiers("+night")
        ActivityScenario.launch(MainActivity::class.java).use {
            it.sees(dark = false)
            choose(Theme.SYSTEM)
            it.sees(dark = true)
        }
    }

    @Test @Config(sdk = [29]) fun `on Android 10 too`() = `the window is as dark as was chosen, whatever the phone is`()

    @Test fun `the phone knows it for the next start`() {
        val phone = shadowOf(app.getSystemService(UiModeManager::class.java))
        choose(Theme.DARK)
        ActivityScenario.launch(MainActivity::class.java).use {
            for ((theme, mode) in listOf(Theme.DARK to UiModeManager.MODE_NIGHT_YES, Theme.LIGHT to UiModeManager.MODE_NIGHT_NO, Theme.SYSTEM to UiModeManager.MODE_NIGHT_AUTO)) {
                choose(theme)
                ShadowLooper.idleMainLooper()
                assertEquals(theme.name, mode, phone.applicationNightMode)
            }
        }
    }

    /** The home screen shows the widget anew when the phone gets dark, without asking the app. */
    @Test fun `the widget has the colours of the home screen, not those of the app`() = runBlocking {
        app.repo.load()
        Example.fill(app)
        for (made in listOf(false, true)) {
            val views = NextWidget.views(app.at(made), app.repo.now(), Example.now)
            for (night in listOf(false, true)) {
                val shown = views.apply(app.at(night), FrameLayout(app))
                fun seen(vararg ids: Int) = ids.map { shown.findViewById<TextView>(it) }.single { it.visibility == View.VISIBLE }.let { it.text.toString() to Color(it.currentTextColor) }
                val look = Look(night, 0)
                assertEquals("made by day/night: $made, shown: $night", "Today" to look.muted, seen(R.id.when1, R.id.late1))
                assertEquals("made by day/night: $made, shown: $night", "Today at 08:00" to look.warn, seen(R.id.when2, R.id.late2))
            }
        }
    }

    @Test fun `what the phone draws has the colours of the pages`() {
        for (night in listOf(false, true)) {
            val look = Look(night, 0)
            val colours = mapOf(
                R.color.ground to look.bg, R.color.widget_ground to look.surface, R.color.widget_text to look.text, R.color.widget_muted to look.muted,
                R.color.widget_warn to look.warn, R.color.widget_accent to look.accent,
            )
            for ((id, colour) in colours) assertEquals("${app.resources.getResourceEntryName(id)}, night: $night", colour.toArgb(), app.at(night).getColor(id))
        }
    }
}
