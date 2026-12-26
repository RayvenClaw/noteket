package at.linuxio.noteket

import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.Lifecycle
import at.linuxio.noteket.backup.Jobs
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.ui.Frame
import at.linuxio.noteket.ui.Look
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Shell
import at.linuxio.noteket.ui.Order
import at.linuxio.noteket.ui.obey
import at.linuxio.noteket.ui.page
import at.linuxio.noteket.ui.receive

class MainActivity : ComponentActivity() {
    /** What the app was opened for, until it has been done. */
    private var order by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        if (savedInstanceState == null) order = intent
        dress(app.store.settings.value.theme.dark(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES))
        swift()
        // the picture with which the phone opens an app stays until there is something to see: no empty page in between
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = app.repo.library.value != null || app.lock.shut.value
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
        setContent {
            val settings by app.store.settings.collectAsState()
            val dark = settings.theme.dark(isSystemInDarkTheme())
            LaunchedEffect(dark) { dress(dark) }
            LaunchedEffect(settings.theme) { tell(settings.theme) }
            val nav = rememberSaveable(saver = Nav.saver) { Nav().apply { app.store.settings.value.start.page.let { if (it != Page.Home) choose(it) } } }
            val scope = rememberCoroutineScope()
            val shell = remember { Shell(app, nav, scope) }
            LaunchedEffect(order) {
                order?.let { obey(shell, it) }
                order = null
            }
            // the list of recent apps, and what records the screen, get nothing while there is a lock
            val memory by app.store.memory.collectAsState()
            LaunchedEffect(memory.lock, memory.secure) { hide(app.lock.on, memory.secure) }
            val shut by app.lock.shut.collectAsState()
            SideEffect { if (shut == app.lock.shut.value && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) cover(false) }
            Frame(shell)
        }
    }

    /** What is seen around the pages: the signs in the phone's bars, and the ground before the first page and under the [cover]. */
    private fun dress(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(style, style)
        window.setBackgroundDrawable(Look(dark, 0).bg.toArgb().toDrawable())
    }

    /** The phone itself draws what is seen while the app starts. Since Android 12 it remembers whether that shall be dark. */
    private fun tell(theme: Theme) {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Theme.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    private fun hide(locked: Boolean, secure: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!locked && !secure)
        // before Android 13 there is only one way for both
        if (secure || locked && Build.VERSION.SDK_INT < 33) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** Some phones show an app like this one 60 pictures a second though they can do 120. They may still go lower to save power. */
    private fun swift() {
        @Suppress("DEPRECATION") val screen = windowManager.defaultDisplay ?: return
        val now = screen.mode
        val best = screen.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    /** Nothing may be seen for even one picture before it is clear whether the app is shut. */
    private fun cover(on: Boolean) {
        findViewById<View>(android.R.id.content).visibility = if (on) View.INVISIBLE else View.VISIBLE
    }

    override fun onStart() {
        super.onStart()
        val lock = (application as App).lock
        val before = lock.shut.value
        lock.come()
        // otherwise the page that asks for the finger takes the cover away once it is there
        if (lock.shut.value == before) cover(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        order = intent
    }

    override fun onStop() {
        super.onStop()
        val lock = (application as App).lock
        if (!isChangingConfigurations) {
            lock.leave()
            if (lock.on) cover(true)
        }
        if ((application as App).backup.due()) Jobs.soon(this)
    }

    private suspend fun obey(shell: Shell, intent: Intent) {
        val action = intent.action.orEmpty()
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val uris = if (action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            else IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            // never a file of our own that another app only names
            return shell.receive(uris.filter { it.scheme == "content" && it.authority != "$packageName.files" })
        }
        val order = Order.entries.firstOrNull { action == "at.linuxio.noteket.${it.name}" } ?: return
        shell.obey(order, intent.data?.takeIf { it.scheme == "noteket" }?.schemeSpecificPart?.toLongOrNull() ?: 0)
    }

    companion object {
        const val PLAN = "at.linuxio.noteket.PLAN"
        const val PET = "at.linuxio.noteket.PET"
        const val FOOD = "at.linuxio.noteket.FOOD"
        const val TICK = "at.linuxio.noteket.TICK"
        const val BACKUP = "at.linuxio.noteket.BACKUP"
        const val PLANNER = "at.linuxio.noteket.PLANNER"
        const val WEIGH = "at.linuxio.noteket.WEIGH"
        const val ADD = "at.linuxio.noteket.ADD"
    }
}
