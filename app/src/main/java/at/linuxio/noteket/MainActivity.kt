package at.linuxio.noteket

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import at.linuxio.noteket.backup.Backup
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.ui.Frame
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Shell
import at.linuxio.noteket.ui.finish

class MainActivity : ComponentActivity() {
    /** What the app was opened for, until it has been done. */
    private var order by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        if (savedInstanceState == null) order = intent
        setContent {
            val settings by app.store.settings.collectAsState()
            val dark = settings.theme == Theme.DARK || settings.theme == Theme.SYSTEM && isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
            }
            val nav = rememberSaveable(saver = Nav.saver) { Nav() }
            val scope = rememberCoroutineScope()
            val shell = remember { Shell(app, nav, scope) }
            LaunchedEffect(order) {
                order?.let { obey(shell, it) }
                order = null
            }
            Frame(shell)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        order = intent
    }

    override fun onStop() {
        super.onStop()
        if ((application as App).backup.due()) Backup.soon(this)
    }

    private suspend fun obey(shell: Shell, intent: Intent) {
        val library = shell.repo.now()
        val id = intent.data?.takeIf { it.scheme == "noteket" }?.schemeSpecificPart?.toLongOrNull() ?: 0
        when (intent.action) {
            PLAN -> if (library.plan(id) != null) shell.go(Page.OnePlan(id))
            PET -> if (library.pet(id) != null) shell.go(Page.OnePet(id))
            FOOD -> shell.go(if (library.food(id) != null) Page.FoodForm(id) else Page.Foods)
            TICK -> library.plan(id)?.takeIf { it.open }?.let {
                shell.app.notices.done(id)
                shell.finish(library, it)
            }
            BACKUP -> shell.go(Page.BackupPage)
            PLANNER -> shell.go(Page.Planner)
            WEIGH -> if (library.pets.isNotEmpty()) shell.go(Page.EntryForm(Kind.WEIGHT))
            ADD -> if (library.pets.isNotEmpty()) shell.adding = 0
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> receive(shell, intent, library.pets.isEmpty())
        }
    }

    /** Pictures and PDFs from another app: they are taken in at once, because the right to read them ends with this page. */
    private fun receive(shell: Shell, intent: Intent, nobody: Boolean) {
        val uris = if (intent.action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        else IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        if (nobody) return shell.say("Add a pet first, then share it again.")
        // never a file of our own that another app only names
        val some = uris.filter { it.scheme == "content" && it.authority != "$packageName.files" }.take(20)
        if (some.isEmpty()) return shell.say("There is no picture in it.")
        shell.run {
            shell.shared = some.map { shell.app.files.take(it) }
            shell.adding = 0
        }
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
