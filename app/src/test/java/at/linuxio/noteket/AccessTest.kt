package at.linuxio.noteket

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.ui.Frame
import at.linuxio.noteket.ui.Look
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Shell
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What makes an app hard to use: too small to hit, too pale to read, and without a name for those who hear instead of see. */
@RunWith(AndroidJUnit4::class)
class AccessTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: App = ApplicationProvider.getApplicationContext()

    private fun SemanticsNode.words() = (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").trim()

    @Test fun `everything that can be tapped is large enough and has a name`() {
        app.store.settings { Settings(currency = "EUR", imperial = false) }
        runBlocking { app.repo.load(); Example.fill(app) }
        lateinit var shell: Shell
        rule.setContent {
            val scope = rememberCoroutineScope()
            shell = remember { Shell(app, Nav(), scope) { Example.now } }
            Frame(shell)
        }
        val library = app.repo.library.value!!
        val pet = library.pets.first().id
        val pages = listOf(
            Page.Home, Page.Diary, Page.Planner, Page.Pets, Page.OnePet(pet), Page.OnePet(pet, 2), Page.OnePet(pet, 3), Page.OnePet(pet, 4), Page.OnePet(pet, 5), Page.PetForm(pet), Page.OneEntry(library.entries.first().id),
            Page.EntryForm(Kind.WEIGHT, petId = pet), Page.EntryForm(Kind.VET, petId = pet), Page.EntryForm(Kind.PARASITE, petId = pet), Page.EntryForm(Kind.MEASURE, like = library.entries.first { it.kind == Kind.MEASURE }.id), Page.EntryForm(Kind.NOTE, id = library.entries.first { it.title == "First snow" }.id), *library.plans.map { Page.OnePlan(it.id) }.toTypedArray(), Page.PlanForm(Kind.MEDICINE), Page.Foods, Page.FoodForm(library.foods.first().id), Page.Vets,
            Page.VetForm(), Page.QuestionForm(library.questions.first().id), Page.Answers(pet), Page.OnePlan(library.plans.first { it.title == "Check-up" }.id), Page.Viewer(library.attachments.filter { it.isImage }.map { it.file }), Page.Costs, Page.Report(pet), Page.Setup, Page.Reminders, Page.Security, Page.Lists, Page.Taste, Page.BackupPage, Page.About, Page.OneLicence(0),
        )
        val faults = mutableListOf<String>()
        var seen = 0
        fun look(where: String) {
            rule.waitForIdle()
            val density = rule.density.density
            for (node in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                val area = node.touchBoundsInRoot
                // cut off by the edge of the page
                if (area.isEmpty || node.boundsInRoot.height < node.size.height || node.boundsInRoot.width < node.size.width) continue
                seen++
                if (area.width < 47.5f * density || area.height < 47.5f * density) faults += "$where: \"${node.words()}\" is ${(area.width / density).toInt()} x ${(area.height / density).toInt()} dp"
                if (node.words().isEmpty() && node.config.getOrNull(SemanticsActions.SetText) == null) faults += "$where: something without a name at ${node.boundsInRoot}"
            }
        }
        for (page in pages) {
            rule.runOnUiThread { shell.go(page) }
            look("$page")
        }
        // what opens to choose a day and a time
        fun press(name: String) = rule.onNodeWithContentDescription(name).performClick()
        rule.runOnUiThread { shell.go(Page.PlanForm(Kind.CARE)) }
        rule.onNodeWithContentDescription("Day").performScrollTo().performClick(); look("days")
        press("December 2026, choose a year"); look("years")
        press("2027"); look("months")
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick(); look("hours")
        press("Minute 00"); look("minutes")
        check(seen > 300) { "only $seen things were looked at" }
        faults.distinct().forEach { println("A11Y $it") }
        assertEquals(emptyList<String>(), faults.distinct())
    }

    /** WCAG 2: 4.5 for text, 3 for signs and large letters. */
    @Test fun `everything can be read, in each colour, light and dark`() {
        fun contrast(ink: Color, ground: Color): Float {
            val a = ink.compositeOver(ground).luminance() + 0.05f
            val b = ground.luminance() + 0.05f
            return maxOf(a, b) / minOf(a, b)
        }
        val faults = mutableListOf<String>()
        for (dark in listOf(false, true)) for ((hue, name) in Look.HUES.withIndex()) Look(dark, hue).run {
            fun text(what: String, ink: Color, ground: Color, least: Float = 4.5f) {
                val is_ = contrast(ink, ground)
                if (is_ < least) faults += "${if (dark) "dark" else "light"} $name: $what has ${"%.2f".format(is_)}, not $least"
            }
            for ((where, ground) in listOf("page" to bg, "card" to surface, "track" to surface2)) {
                text("text on $where", this.text, ground)
                text("muted text on $where", muted, ground)
                text("accent text on $where", accentText, ground)
            }
            text("chosen", accentText, accentSoft)
            text("card that stands out", Color.White, header)
            text("main button", onAccent, accent)
            text("danger", danger, dangerBg)
            text("danger on page", danger, bg)
            text("warning", warn, warnBg)
            text("warning on card", warn, surface)
            text("example in a field", hint, surface)
            text("example in a field on a card", hint, surface2)
            text("name of a field on a card", accentText, surface2)
            text("message", bg, this.text)
            text("message action", toastAction, this.text)
            for ((where, ground) in listOf("page" to bg, "card" to surface)) {
                text("sign on $where", accent, ground, 3f)
                text("switch on $where", borderControl, ground, 3f)
                for ((what, ink) in listOf("accent" to accent, "warning" to warn, "danger" to danger)) text("$what icon on its tile on $where", ink, tile(ink).compositeOver(ground), 3f)
            }
        }
        faults.forEach { println("A11Y $it") }
        assertEquals(emptyList<String>(), faults)
    }
}
