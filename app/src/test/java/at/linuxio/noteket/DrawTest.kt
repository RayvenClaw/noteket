package at.linuxio.noteket

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.*
import at.linuxio.noteket.ui.*
import at.linuxio.noteket.logic.NOON
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.toLocalDate
import kotlinx.datetime.LocalTime
import kotlin.system.measureNanoTime
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** How much work it is to open a page and to scroll. It prints times that say something only when compared with each other. */
@RunWith(AndroidJUnit4::class)
class DrawTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: App = ApplicationProvider.getApplicationContext()

    /** Looks at the main thread once a millisecond and counts what it finds it at. */
    private fun profile(work: () -> Unit) {
        val main = Thread.currentThread()
        val self = HashMap<String, Int>()
        val own = HashMap<String, Int>()
        var n = 0
        var on = true
        val watcher = Thread {
            while (on) {
                val stack = main.stackTrace
                if (stack.isNotEmpty()) {
                    n++
                    stack.map { it.className.substringAfterLast('.') + "." + it.methodName }.toSet().forEach { own.merge(it, 1, Int::plus) }
                    self.merge(stack[0].className + "." + stack[0].methodName, 1, Int::plus)
                }
                Thread.sleep(1)
            }
        }.apply { start() }
        work()
        on = false
        watcher.join()
        for ((what, times) in own.entries.sortedByDescending { it.value }.take(260)) println("DRAW in %5.1f%% %s".format(100.0 * times / n, what))
        for ((what, times) in self.entries.sortedByDescending { it.value }.take(25)) println("DRAW at %5.1f%% %s".format(100.0 * times / n, what))
    }

    @Test fun `opening and scrolling`() {
        runBlocking {
            app.repo.load()
            Example.fill(app)
            val pet = app.repo.now().pets.first().id
            for (i in 1L..600L) app.repo.save(Entry(kind = Kind.entries[(i % 12).toInt()], title = "Title $i", note = "Some words", date = Example.now.toLocalDate().minusDays(i), time = LocalTime.NOON, value = 4000.0), listOf(pet), emptyList())
        }
        lateinit var shell: Shell
        rule.setContent {
            val scope = rememberCoroutineScope()
            shell = remember { Shell(app, Nav(), scope) { Example.now } }
            Frame(shell)
        }
        rule.waitForIdle()
        val pet = app.repo.library.value!!.pets.first().id
        val pages = listOf(
            "diary" to Page.Diary, "planner" to Page.Planner, "pets" to Page.Pets, "pet" to Page.OnePet(pet), "entry form" to Page.EntryForm(Kind.VET, petId = pet), "plan form" to Page.PlanForm(Kind.MEDICINE), "pet form" to Page.PetForm(pet),
            "settings" to Page.Setup, "backup" to Page.BackupPage, "food form" to Page.FoodForm(), "report" to Page.Report(pet),
        )
        fun open(page: Page) = measureNanoTime { rule.runOnUiThread { shell.go(page) }; rule.waitForIdle() } / 1e6
        for ((_, page) in pages) { open(page); open(Page.Home) }
        for ((name, page) in pages) println("DRAW open %-12s %7.1f ms".format(name, (1..6).minOf { open(page).also { open(Page.Home) } }))
        open(Page.Diary)
        val list = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        fun scroll() = measureNanoTime { for (i in 0..300 step 6) list.performScrollToIndex(i) } / 1e6
        scroll()
        println("DRAW scroll 300 rows    %7.1f ms".format((1..4).minOf { scroll() }))
        if (System.getProperty("profile") == "true") profile { repeat(12) { scroll() } }
    }
}
