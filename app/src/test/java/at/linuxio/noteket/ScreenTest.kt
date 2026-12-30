package at.linuxio.noteket

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipe
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.*
import at.linuxio.noteket.data.HomePart
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Start
import at.linuxio.noteket.data.homeParts
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.phone.Images
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.words
import at.linuxio.noteket.ui.Frame
import at.linuxio.noteket.ui.Look
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Question
import at.linuxio.noteket.ui.Shell
import at.linuxio.noteket.ui.receive
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The app as somebody uses it: by what can be read on the screen, and by touching it. */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: App = ApplicationProvider.getApplicationContext()
    private val pictures = System.getProperty("screenshots").orEmpty()
    private lateinit var shell: Shell
    private val library get() = app.repo.library.value!!

    @Before fun start() {
        Locale.setDefault(Locale.forLanguageTag("de-AT"))
        app.store.settings { Settings(currency = "EUR", imperial = false) }
    }

    private fun open(example: Boolean, page: Page = Page.Home) {
        runBlocking {
            app.repo.load()
            if (example) Example.fill(app)
        }
        rule.setContent {
            val scope = rememberCoroutineScope()
            shell = remember { Shell(app, Nav(), scope) { Example.now }.also { if (page != Page.Home) it.go(page) } }
            Frame(shell)
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        if (pictures.isNotEmpty()) captureScreenRoboImage(File(pictures, "$name.png").path)
    }

    private fun go(page: Page) {
        rule.runOnUiThread { shell.go(page) }
        settle()
    }

    /** The pictures of a page are read beside it. */
    private fun settle() {
        rule.waitForIdle()
        repeat(6) { Thread.sleep(25); rule.waitForIdle() }
    }

    private fun tap(text: String, all: Boolean = false) = rule.onAllNodes(if (all) hasText(text, substring = true) else hasText(text)).filterToOne(hasClickAction()).let {
        runCatching { it.performScrollTo() }
        it.performClick()
        rule.waitForIdle()
    }

    private fun press(description: String) { rule.onNodeWithContentDescription(description).performClick(); rule.waitForIdle() }
    private fun type(field: String, text: String) {
        val node = rule.onNode(hasSetTextAction() and hasContentDescription(field))
        runCatching { node.performScrollTo() }
        node.performTextReplacement(text)
        rule.waitForIdle()
    }

    private fun waitFor(what: String, check: () -> Boolean) = rule.waitUntil(what, 5000) { check() }
    private fun see(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 5000)

    @Test fun `from nothing to the first weight`() {
        open(example = false)
        see("Who lives with you?")
        shot("00-welcome")
        tap("Add your first pet")
        shot("01-new-pet")
        tap("Save")
        see("Give it a name first.")
        type("Name", "Mimi")
        tap("Cat")
        tap("Female")
        tap("Save")
        waitFor("the pet") { library.pets.size == 1 }
        see("Complete Mimi's page")
        assertEquals(Species.CAT to Sex.FEMALE, library.pets.single().let { it.species to it.sex })
        shot("02-pet-new")
        press("Add for Mimi")
        shot("03-add")
        // the tab of the page behind the sheet has the same name
        rule.onAllNodes(hasText("Weight") and hasClickAction()).onLast().performClick()
        tap("Save")
        see("Type the weight first.")
        // the keyboard is there already
        rule.onNode(hasSetTextAction() and hasContentDescription("Weight")).assertIsFocused()
        type("Weight", "4,35")
        press("5 of 9, Ideal")
        shot("04-weight")
        tap("Save")
        waitFor("the weight") { library.entries.size == 1 }
        assertEquals(4350.0 to 5, library.entries.single().let { it.value to it.score })
        see("4,35 kg")
    }

    @Test fun `other notes leave a weight in pounds exactly as it was`() {
        open(example = true)
        app.store.settings { it.copy(imperial = true) }
        val weight = library.entries.first { it.kind == Kind.WEIGHT }
        go(Page.EntryForm(Kind.WEIGHT, weight.id))
        type("Notes", "after breakfast")
        tap("Save")
        waitFor("the note") { library.entry(weight.id)!!.note == "after breakfast" }
        assertEquals(weight.value!!, library.entry(weight.id)!!.value!!, 0.0)
    }

    @Test fun `other notes do not begin a finished plan again`() {
        open(example = true)
        val plan = library.plans.first { it.title == "Check-up" }
        runBlocking { app.repo.save(plan.copy(done = true), listOf(plan.petId)) }
        go(Page.PlanForm(plan.kind, plan.id))
        type("Notes", "all was fine")
        tap("Save")
        waitFor("the note") { library.plan(plan.id)!!.note == "all was fine" }
        assertEquals(plan.copy(done = true, note = "all was fine"), library.plan(plan.id))
    }

    @Test fun `weighed on the arm`() {
        open(example = true, Page.EntryForm(Kind.WEIGHT))
        rule.onNode(hasText("Hoppel") and hasClickAction()).performClick()
        tap("Weighed on my arm", all = true)
        type("You with Hoppel", "72,4")
        type("You alone (kg)", "70,3")
        see("2,1 kg")
        tap("Save")
        waitFor("the weight") { library.entries.any { it.value != null && it.value!! in 2099.9..2100.1 } }
    }

    @Test fun `a tablet twice a day, from the plan to the tick`() {
        open(example = true, Page.PlanForm(Kind.MEDICINE))
        tap("Mimi")
        type("Which medicine", "Antibiotic")
        type("How much", "Half a tablet")
        type("Left in the package", "7")
        type("Taken each time", "0,5")
        see("Enough for 14 days")
        shot("10-plan-medicine")
        tap("Save")
        waitFor("the plan") { library.plans.any { it.title == "Antibiotic" } }
        see("Saved")
        val plan = library.plans.first { it.title == "Antibiotic" }
        assertEquals(listOf(1, 7.0, 0.5, LocalDate.of(2026, 12, 25)), listOf(plan.every, plan.stock, plan.perDose, plan.due))
        go(Page.OnePlan(plan.id))
        shot("11-plan")
        tap("Done")
        waitFor("the entry") { library.entries.any { it.planId == plan.id } }
        assertEquals(6.5 to LocalDate.of(2026, 12, 26), library.plan(plan.id)!!.let { it.stock to it.due })
        tap("Undo")
        waitFor("it to be taken back") { library.entries.none { it.planId == plan.id } }
        assertEquals(plan, library.plan(plan.id))
    }

    @Test fun `a new tablet for the morning does not begin with being late`() {
        open(example = true, Page.PlanForm(Kind.MEDICINE))
        tap("Mimi")
        type("Which medicine", "Antibiotic")
        tap("Mornings")
        tap("Save")
        waitFor("the plan") { library.plans.any { it.title == "Antibiotic" } }
        // it is half past two
        assertEquals(LocalDate.of(2026, 12, 26) to LocalTime.of(8, 0), library.plans.first { it.title == "Antibiotic" }.let { it.due to it.dueTime })
    }

    @Test fun `several measurements of one day follow each other`() {
        open(example = true)
        val pet = library.pets.first { it.name == "Mimi" }.id
        runBlocking {
            for ((hour, value) in listOf(8 to 39.9, 13 to 39.4, 19 to 38.6)) app.repo.save(
                Entry(kind = Kind.MEASURE, measure = Measure.TEMPERATURE, date = LocalDate.of(2026, 12, 24), time = LocalTime.of(hour, 0), value = value), listOf(pet), emptyList(), null, Example.now,
            )
        }
        go(Page.OnePet(pet, 3))
        rule.onNodeWithText("Add a measurement").performScrollTo()
        see("38,6 °C")
        see("24 Dec 2026  ·  19:00")
        shot("14b-fever")
        // and an axis with round numbers in pounds
        app.store.settings { it.copy(imperial = true) }
        go(Page.OnePet(library.pets.first { it.name == "Rex" }.id, 2))
        see("63,71 lb")
        shot("14c-pounds")
    }

    @Test fun `another package of a medicine`() {
        open(example = true)
        see("Running low")
        shot("12a-running-low")
        val plan = library.plans.first { it.title == "Meloxicam" }
        tap("Enough for 5 more days", all = true)
        see("Left in the package")
        tap("New package")
        type("Tablets, millilitres or drops", "x")
        tap("Add")
        see("That is not an amount.")
        tap("New package")
        type("Tablets, millilitres or drops", "30")
        shot("12b-new-package")
        tap("Add")
        waitFor("the package") { library.plan(plan.id)!!.stock == 41.0 }
        tap("Undo")
        waitFor("it to be taken back") { library.plan(plan.id) == plan }
    }

    @Test fun `done yesterday, and ticked off today`() {
        open(example = true)
        val plan = library.plans.first { it.title == "Nails" }
        go(Page.OnePlan(plan.id))
        shot("60c-plan-earlier")
        tap("Done on an earlier day")
        tap("Choose")
        waitFor("the entry") { library.entries.any { it.planId == plan.id } }
        assertEquals(LocalDate.of(2026, 12, 24) to null, library.entries.first { it.planId == plan.id }.let { it.date to it.time })
        assertEquals(LocalDate.of(2027, 2, 4), library.plan(plan.id)!!.due)
        see("Done yesterday")
        tap("Undo")
        waitFor("it to be taken back") { library.plan(plan.id) == plan && library.entries.none { it.planId == plan.id } }
        // of a tablet that is due today none was forgotten
        go(Page.OnePlan(library.plans.first { it.title == "Meloxicam" }.id))
        rule.onNodeWithText("Done on an earlier day").assertDoesNotExist()
    }

    @Test fun `breaths are counted by tapping`() {
        open(example = true)
        go(Page.EntryForm(Kind.MEASURE, petId = library.pets.first { it.name == "Mimi" }.id))
        tap("Breaths at rest")
        rule.onNodeWithText("Tap with every breath").performScrollTo()
        shot("5g-breaths")
        rule.mainClock.autoAdvance = false
        fun count(taps: Int, every: Long) {
            rule.onNodeWithText("Tap with every breath").performClick()
            rule.mainClock.advanceTimeBy(every)
            for (i in 2..taps) {
                rule.onNodeWithText("${i - 1}").performClick()
                rule.mainClock.advanceTimeBy(every)
            }
        }
        count(5, 1500)
        if (pictures.isNotEmpty()) captureScreenRoboImage(File(pictures, "5g-breaths-counting.png").path)
        // stopped: nothing is written down
        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Tap with every breath").assertIsDisplayed()
        count(20, 1500)
        rule.mainClock.advanceTimeBy(500)
        // one tap too many does not begin anew
        rule.onNodeWithText("20").performClick()
        rule.mainClock.advanceTimeBy(3000)
        rule.onNodeWithText("Tap with every breath").assertExists()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        see("is a lot for a dog or a cat")
        shot("5g-breaths-many")
        tap("Save")
        waitFor("the measurement") { library.entries.any { it.measure == Measure.BREATHS && it.date == LocalDate.of(2026, 12, 25) } }
        assertEquals(40.0, library.entries.first { it.measure == Measure.BREATHS }.value!!, 1.0)
    }

    @Test fun `a treatment of seven days`() {
        open(example = true)
        go(Page.PlanForm(Kind.MEDICINE, petId = library.pets.first { it.name == "Mimi" }.id))
        type("Which medicine", "Antibiotic")
        tap("7 days")
        shot("61b-treatment")
        // the length stays when it begins another day
        rule.onNodeWithContentDescription("First day").performScrollTo().performClick()
        press("Saturday, 26 Dec 2026")
        tap("Choose")
        tap("Save")
        waitFor("the plan") { library.plans.any { it.title == "Antibiotic" } }
        library.plans.first { it.title == "Antibiotic" }.let {
            assertEquals(LocalDate.of(2026, 12, 26), it.due)
            assertEquals(LocalDate.of(2027, 1, 1), it.last)
        }
    }

    @Test fun `a fever is pointed out, for a dog and a cat`() {
        open(example = true)
        for ((name, high) in listOf("Rex" to true, "Hoppel" to false)) {
            go(Page.EntryForm(Kind.MEASURE, petId = library.pets.first { it.name == name }.id))
            tap("Temperature")
            type("Temperature in °C", "39.2")
            rule.onNodeWithText("is high for a dog or a cat", substring = true).assertDoesNotExist()
            type("Temperature in °C", "39.6")
            rule.onAllNodesWithText("is high for a dog or a cat", substring = true).assertCountEquals(if (high) 1 else 0)
            if (high) shot("5g-fever")
        }
    }

    @Test fun `measurements of a time that can be chosen`() {
        open(example = true)
        val mimi = library.pets.first { it.name == "Mimi" }.id
        go(Page.OnePet(mimi, 3))
        see("Breaths at rest")
        rule.onNodeWithText("3 months").assertDoesNotExist()
        runBlocking { for (days in listOf(500L, 200L)) app.repo.save(Entry(kind = Kind.MEASURE, measure = Measure.BREATHS, value = 55.0, date = LocalDate.of(2026, 12, 25).minusDays(days)), listOf(mimi), emptyList()) }
        see("3 months")
        rule.onNodeWithContentDescription("From 55 per minute", substring = true).assertExists()
        tap("3 months")
        rule.onNodeWithContentDescription("From 55 per minute", substring = true).assertDoesNotExist()
        shot("33b-measurements")
    }

    @Test fun `expenses beside those of the year before`() {
        open(example = true)
        runBlocking { for (day in listOf(LocalDate.of(2025, 12, 1), LocalDate.of(2025, 12, 30))) app.repo.save(Entry(kind = Kind.VET, date = day, cost = 12300), listOf(library.pets.first().id), emptyList()) }
        go(Page.Costs)
        see("By this day in 2025 it was 123")
        shot("65b-costs-before")
        tap("2025")
        see("in 2025, tap a month")
        rule.onNodeWithText("in 2024", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test fun `a picture is taken out of a form also beside the small sign`() {
        open(example = true)
        go(Page.EntryForm(Kind.NOTE, id = library.entries.first { it.title == "First snow" }.id))
        rule.onAllNodesWithContentDescription("Remove picture").assertCountEquals(2)
        rule.onAllNodesWithContentDescription("Remove picture").onFirst().performScrollTo()
        shot("5a-pictures")
        rule.onAllNodesWithContentDescription("Remove picture").onFirst().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.3f, height * 0.7f)) }
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Remove picture").assertCountEquals(1)
    }

    @Test fun `how often a symptom came, and when the next heat is likely`() {
        open(example = true)
        val rex = library.pets.first { it.name == "Rex" }.id
        go(Page.OneEntry(library.entries.first { it.title == "Limping" }.id))
        rule.onNodeWithText("How often").assertDoesNotExist()
        runBlocking {
            for (days in listOf(20L, 26L, 75L, 200L)) app.repo.save(Entry(kind = Kind.SYMPTOM, title = "Limping", date = LocalDate.of(2026, 12, 25).minusDays(days)), listOf(rex), emptyList())
            app.repo.save(library.pet(rex)!!.copy(sex = Sex.FEMALE))
            for (days in listOf(60L, 250L)) app.repo.save(Entry(kind = Kind.HEAT, date = LocalDate.of(2026, 12, 25).minusDays(days)), listOf(rex), emptyList())
        }
        see("5 times in twelve months")
        shot("41b-how-often")
        go(Page.OnePet(rex, 3))
        see("The next heat is likely around 4 May 2027")
    }

    @Test fun `an appointment becomes a visit with costs and a follow-up`() {
        open(example = true)
        val plan = library.plans.first { it.title == "Check-up" }
        go(Page.OnePlan(plan.id))
        tap("Done")
        rule.waitUntilAtLeastOneExists(hasContentDescription("What the vet found"), 5000)
        type("What the vet found", "All fine")
        type("Cost in EUR", "85,50")
        shot("12-visit")
        tap("Save")
        waitFor("the visit") { library.entries.any { it.planId == plan.id } }
        val visit = library.entries.first { it.planId == plan.id }
        assertEquals(listOf("All fine", 8550L, "Check-up", plan.vetId, plan.petId), listOf(visit.diagnosis, visit.cost, visit.title, visit.vetId, visit.petId))
        assertTrue(library.plan(plan.id)!!.done)
    }

    @Test fun `a vaccination reminds of the next one`() {
        open(example = true, Page.EntryForm(Kind.VACCINE))
        tap("Mimi")
        tap("Leukaemia")
        tap("1 year")
        shot("13-vaccination")
        tap("Save")
        waitFor("the plan") { library.plans.any { it.title == "Leukaemia" } }
        assertEquals(LocalDate.of(2027, 12, 25), library.plans.first { it.title == "Leukaemia" }.due)
    }

    @Test fun `days and times are chosen by touch`() {
        open(example = true, Page.PlanForm(Kind.CARE))
        tap("Rex")
        tap("Nails")
        rule.onNodeWithContentDescription("Day").performScrollTo().performClick()
        shot("17-day")
        press("Thursday, 31 Dec 2026")
        tap("Choose")
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick()
        shot("18-time")
        tap("Choose")
        tap("Save")
        waitFor("the plan") { library.plans.any { it.title == "Nails" && it.due == LocalDate.of(2026, 12, 31) } }
        assertEquals(LocalTime.of(14, 0), library.plans.first { it.due == LocalDate.of(2026, 12, 31) }.dueTime)
    }

    @Test fun `a day long ago is a few taps away, and none that cannot be`() {
        open(example = true, Page.PetForm())
        fun birthday() = rule.onNodeWithContentDescription("Birthday").performScrollTo().performClick()
        birthday()
        // today is the last day a pet can be born on
        rule.onNodeWithContentDescription("Next month").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Sunday, 27 Dec 2026").assertIsNotEnabled()
        press("Previous month")
        rule.onNodeWithContentDescription("November 2026, choose a year").assertExists()
        rule.onNodeWithContentDescription("Monday, 2 Nov 2026").performTouchInput { swipeRight(startX = 0f, endX = 600f) }
        rule.waitForIdle()
        press("October 2026, choose a year")
        shot("17b-years")
        rule.onNodeWithContentDescription("2026").assertIsSelected()
        press("2017")
        shot("17c-months")
        press("February 2017")
        rule.onNodeWithContentDescription("Wednesday, 29 Feb 2017").assertDoesNotExist()
        press("Tuesday, 28 Feb 2017")
        tap("Choose")
        see("28 Feb 2017")
        // what was chosen is there again, and nothing happens without "Choose"
        birthday()
        rule.onNodeWithContentDescription("Tuesday, 28 Feb 2017").assertIsSelected()
        press("Wednesday, 1 Feb 2017")
        tap("Cancel")
        see("28 Feb 2017")
    }

    @Test fun `every minute can be chosen`() {
        open(example = true, Page.PlanForm(Kind.CARE))
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick()
        press("0 o'clock")
        // on to the minutes by itself
        press("0 minutes")
        press("One minute less")
        shot("18b-minutes")
        rule.onNodeWithContentDescription("Minute 59").assertIsSelected()
        press("One minute more")
        press("35 minutes")
        press("One minute more")
        press("One minute more")
        tap("Choose")
        see("00:37")
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick()
        press("Minute 37")
        press("Hour 00")
        press("23 o'clock")
        tap("Choose")
        see("23:37")
    }

    @Test fun `restoring comes first on a new phone`() {
        open(example = false)
        tap("Restore a backup instead")
        see("Choose the newest file from Download/noteket")
        shot("19-restore")
    }

    @Test fun `leaving with something typed asks first`() {
        open(example = true, Page.EntryForm(Kind.NOTE))
        type("Notes", "Something long")
        press("Back")
        see("Discard what you typed?")
        shot("14-discard")
        tap("Keep writing")
        press("Back")
        tap("Discard")
        see("To do today")
        assertTrue(library.entries.none { it.note == "Something long" })
    }

    @Test fun `search and delete with a way back`() {
        open(example = true)
        press("Search")
        rule.onNode(hasSetTextAction()).performTextInput("tartar")
        see("Teeth")
        rule.onNodeWithText("First snow").assertDoesNotExist()
        shot("15-search")
        tap("Teeth", all = true)
        see("Tooth pulled")
        press("Delete")
        waitFor("it to go") { library.entries.none { it.title == "Teeth" } }
        tap("Undo")
        waitFor("it to come back") { library.entries.any { it.title == "Teeth" } }
    }

    @Test fun `search shows contacts, plans and pets as well`() {
        open(example = true)
        press("Search")
        rule.onNode(hasSetTextAction()).performTextInput("huber")
        see("Contacts")
        // seen from the top
        rule.onNodeWithText("Planned").assertIsDisplayed()
        shot("15b-search-all")
        rule.onNode(hasSetTextAction()).performTextReplacement("0400981")
        see("European shorthair")
        rule.onNode(hasSetTextAction()).performTextReplacement("zzz")
        see("Nothing found")
    }

    @Test fun `a word with a slip finds what was meant, and says so`() {
        open(example = true)
        press("Search")
        rule.onNode(hasSetTextAction()).performTextInput("limpping")
        see("Nothing has “limpping”. This has “limping”.")
        see("Limping")
        shot("15c-search-slip")
        rule.onNode(hasSetTextAction()).performTextReplacement("limping")
        rule.waitUntilDoesNotExist(hasText("Nothing has", substring = true), 5000)
    }

    @Test fun `a weight that cannot be is asked about before it is saved`() {
        open(example = true)
        val pet = library.pets.first { it.name == "Mimi" }
        val before = library.weights(pet.id)
        go(Page.EntryForm(Kind.WEIGHT, petId = pet.id))
        type("Weight", "43,5")
        tap("Save")
        see("Is 43,5 kg right?")
        shot("08b-weight-slip")
        tap("Change it")
        assertEquals(before, library.weights(pet.id))
        // the page and what was typed are still there
        type("Weight", "44")
        tap("Save")
        tap("Save it")
        waitFor("the weight") { library.weights(pet.id).size == before.size + 1 }
        assertEquals(44_000.0, library.weights(pet.id).last().value!!, 0.01)
        assertEquals(Page.Home, shell.nav.top.page)
    }

    @Test fun `out of the trash`() {
        open(example = true)
        go(Page.OneEntry(library.entries.first { it.title == "Limping" }.id))
        press("Delete")
        waitFor("it to go") { library.entries.none { it.title == "Limping" } }
        go(Page.TrashPage)
        see("Rex: Limping")
        shot("73-trash")
        tap("Bring back")
        waitFor("it to come back") { library.entries.any { it.title == "Limping" } }
        see("Nothing here")
    }

    @Test fun `the same once more`() {
        open(example = true)
        val old = library.entries.first { it.title == "Scratching post" }
        go(Page.OneEntry(old.id))
        press("Enter it again for today")
        tap("Save")
        waitFor("the second one") { library.entries.count { it.title == "Scratching post" } == 2 }
        val new = library.entries.first { it.title == "Scratching post" }
        assertEquals(listOf(old.cost, old.petId, LocalDate.of(2026, 12, 25)), listOf(new.cost, new.petId, new.date))
    }

    @Test fun `pushing a plan to the right ticks it off`() {
        open(example = true, Page.Planner)
        rule.onNode(hasText("Nails") and hasClickAction()).performTouchInput { swipeRight(startX = 100f, endX = width * 0.9f) }
        waitFor("the entry") { library.entries.any { it.title == "Nails" } }
        // a small push does nothing
        val before = library.entries.size
        rule.onNode(hasText("Meloxicam") and hasClickAction()).performTouchInput { swipeRight(startX = 100f, endX = 200f, durationMillis = 800) }
        rule.waitForIdle()
        assertEquals(before, library.entries.size)
    }

    @Test fun `leaving right after ticking off does not lose it`() {
        open(example = true)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Done with Nails").performClick()
        rule.mainClock.advanceTimeBy(50)
        rule.runOnUiThread { shell.go(Page.Diary) }
        rule.mainClock.autoAdvance = true
        waitFor("the entry") { library.entries.any { it.title == "Nails" } }
        rule.waitForIdle()
        assertEquals(1, library.entries.count { it.title == "Nails" })
    }

    @Test fun `a new contact is chosen in the form it was made from`() {
        open(example = true, Page.EntryForm(Kind.VET))
        tap("Mimi")
        tap("New contact")
        type("Name", "Dr. Neu")
        tap("Save")
        rule.waitUntilAtLeastOneExists(hasContentDescription("What for"), 5000)
        tap("Save")
        waitFor("the visit") { library.vet(library.entries.first { it.kind == Kind.VET }.vetId)?.name == "Dr. Neu" }
    }

    @Test fun `a pet's pages lie side by side`() {
        open(example = true)
        go(Page.OnePet(library.pets.first { it.name == "Rex" }.id))
        see("Arthritis")
        rule.onRoot().performTouchInput { swipeLeft() }
        settle()
        see("December 2026")
        tap("Weight")
        see("Add a weight")
    }

    @Test fun `only the age is known`() {
        open(example = false, Page.PetForm())
        type("Name", "Findus")
        tap("I only know how old it is")
        type("Years", "3")
        type("Months", "6")
        shot("28-age")
        tap("Save")
        waitFor("the pet") { library.pets.isNotEmpty() }
        assertEquals(LocalDate.of(2023, 6, 25) to true, library.pets.single().let { it.birthday to it.birthdayGuess })
        see("about 3 years 6 months")
        // a finger that slipped must not make a day that no backup may hold
        go(Page.PetForm())
        type("Name", "Methuselah")
        tap("I only know how old it is")
        type("Years", "999")
        tap("Save")
        waitFor("the pet") { library.pets.size == 2 }
        assertEquals(null, at.linuxio.noteket.backup.Archive.flaw(library))
        assertEquals(1826, library.pets.last().birthday!!.year)
    }

    @Test fun `a face in the circle`() {
        open(example = true)
        val pet = library.pets.first { it.name == "Rex" }
        go(Page.PetForm(pet.id))
        press("Move the picture")
        settle()
        see("Move and enlarge")
        rule.onNodeWithContentDescription("Picture; move it with one finger, enlarge it with two").performTouchInput { pinch(Offset(400f, 700f), Offset(200f, 500f), Offset(600f, 900f), Offset(850f, 1150f)) }
        shot("29-crop")
        tap("Use it")
        settle()
        waitFor("the dialog to go") { rule.onAllNodesWithText("Move and enlarge").fetchSemanticsNodes().isEmpty() }
        tap("Save")
        waitFor("another picture") { library.pet(pet.id)!!.photo != pet.photo }
        assertTrue(app.files.file(library.pet(pet.id)!!.photo!!).exists())
    }

    @Test fun `later, from the page of the plan`() {
        open(example = true)
        val plan = library.plans.first { it.title == "Nails" }
        go(Page.OnePlan(plan.id))
        tap("Later")
        shot("60b-later")
        tap("In 3 days")
        waitFor("the other day") { library.plan(plan.id)!!.due == LocalDate.of(2026, 12, 28) }
        see("Moved to")
        tap("Undo")
        waitFor("it to be back") { library.plan(plan.id)!!.due == plan.due }
    }

    @Test fun `from a day in the calendar`() {
        open(example = true, Page.Planner)
        tap("Calendar")
        press("28 Dec 2026, something to do")
        tap("Plan")
        rule.waitUntilAtLeastOneExists(hasText("28 Dec 2026"), 5000)
        press("Back")
        press("22 Dec 2026, with entries")
        tap("Add an entry")
        see("Add on Tue 22 Dec")
        shot("24b-add-on-a-day")
        rule.onAllNodes(hasText("Care") and hasClickAction()).onLast().performClick()
        rule.waitForIdle()
        tap("Mimi")
        tap("Brushing")
        tap("Save")
        waitFor("the entry") { library.entries.any { it.title == "Brushing" } }
        assertEquals(LocalDate.of(2026, 12, 22), library.entries.first { it.title == "Brushing" }.date)
    }

    @Test fun `what is typed narrows what is offered`() {
        open(example = true, Page.EntryForm(Kind.SYMPTOM))
        see("Vomiting")
        type("What did you notice", "cou")
        see("Coughing")
        rule.onNodeWithText("Vomiting").assertDoesNotExist()
        tap("Coughing")
        see("Vomiting")
    }

    /** The app with PDFs of three pages: the PDFs of the phone are not there in a test. */
    private fun viewer(files: List<String>, pages: Int = 3) {
        val images = object : Images by app.files.images {
            override fun pdfPages(file: File) = pages
            override fun pdfPage(file: File, page: Int, longest: Int): Picture? {
                asked += page to longest
                return Bitmap.createBitmap(longest * 7 / 10, longest, Bitmap.Config.ARGB_8888).apply { eraseColor(listOf(Color.RED, Color.GREEN, Color.BLUE)[page]) }
            }
        }
        val core = object : Core by app { override val files = Files(app.disk, images) }
        runBlocking { app.repo.load() }
        rule.setContent {
            val scope = rememberCoroutineScope()
            shell = remember { Shell(core, Nav(), scope) { Example.now }.also { it.go(Page.Viewer(files)) } }
            Frame(shell)
        }
        settle()
    }

    private val asked = java.util.concurrent.CopyOnWriteArrayList<Pair<Int, Int>>()
    private val pdf = "00000000-0000-0000-0000-000000000001.pdf"
    private fun left(description: String) = rule.onNodeWithContentDescription(description).fetchSemanticsNode().positionInRoot.x

    @Test fun `a PDF can be looked at closely`() {
        viewer(listOf(pdf))
        val before = left("Page 1")
        assertTrue("not sharper than needed", asked.isNotEmpty() && asked.all { it.second == 1800 })
        rule.onRoot().performTouchInput { doubleClick(center) }
        settle()
        assertTrue("larger", left("Page 1") < before - 100)
        assertTrue("and sharper: $asked", asked.any { it.second > 1800 })
        shot("67c-pdf-closer")
        // pushed on and on it goes to the last page, and never out of sight
        repeat(25) { rule.onRoot().performTouchInput { swipe(Offset(width * 0.6f, height * 0.75f), Offset(width * 0.4f, height * 0.25f), 150) }; rule.waitForIdle() }
        rule.onNodeWithContentDescription("Page 3").assertIsDisplayed()
        val last = rule.onNodeWithContentDescription("Page 3").fetchSemanticsNode().boundsInRoot
        assertTrue("its corner is on the screen: $last", last.right <= rule.onRoot().fetchSemanticsNode().size.width && last.height > 200)
        repeat(25) { rule.onRoot().performTouchInput { swipe(Offset(width * 0.4f, height * 0.25f), Offset(width * 0.6f, height * 0.75f), 150) }; rule.waitForIdle() }
        rule.onNodeWithContentDescription("Page 1").assertIsDisplayed()
        assertTrue("and back to its other corner", left("Page 1") >= 0)
        rule.onRoot().performTouchInput { doubleClick(center) }
        settle()
        assertEquals("as it was", before, left("Page 1"), 1f)
        assertTrue(shell.nav.top.page is Page.Viewer)
    }

    @Test fun `what cannot be shown says so`() {
        viewer(listOf(pdf), pages = 0)
        see("This cannot be shown")
        shot("67d-broken")
        go(Page.Viewer(listOf("00000000-0000-0000-0000-000000000002.jpg")))
        see("missing or damaged")
        press("Back")
        see("Another app may be able to open it")
    }

    @Test fun `a double tap by a finger that trembles makes a picture small again`() {
        open(example = true)
        go(Page.Viewer(library.attachments.map { it.file }.distinct()))
        fun twice() {
            rule.onRoot().performTouchInput {
                repeat(2) { down(center); moveBy(Offset(3f, 2f)); moveBy(Offset(-2f, 2f)); up(); advanceEventTime(80) }
            }
            settle()
        }
        val before = left("Picture")
        twice()
        assertTrue("large", left("Picture") < before - 100)
        // sideways it is moved, and the next one does not come
        rule.onRoot().performTouchInput { swipe(Offset(width * 0.7f, height * 0.5f), Offset(width * 0.4f, height * 0.5f), 800) }
        settle()
        see("1 of ")
        twice()
        assertEquals("as it was", before, left("Picture"), 1f)
    }

    @Test fun `one file that is broken does not take the others with it`() {
        open(example = true)
        val good = app.files.file(library.attachments.first { it.isImage }.file)
        val bad = File(app.cacheDir, "bad.jpg").apply { writeText("no picture") }
        rule.runOnUiThread { shell.run { shell.receive(listOf(good, bad, good).map(Uri::fromFile)) } }
        waitFor("the sheet") { shell.adding != null }
        assertEquals(2, shell.shared.size)
        see("What are these about? (1 could not be taken)")
    }

    @Test fun `a page about something deleted further up is left out on the way back`() {
        open(example = true)
        val limping = library.entries.first { it.title == "Limping" }
        go(Page.OneEntry(limping.id))
        go(Page.OnePet(limping.petId))
        go(Page.OneEntry(limping.id))
        press("Delete")
        waitFor("it to go") { library.entry(limping.id) == null }
        assertEquals(Page.OnePet(limping.petId), shell.nav.top.page)
        press("Back")
        settle()
        assertEquals(Page.Home, shell.nav.top.page)
        see("To do today")
    }

    @Test fun `from a picture to its entry, and on to the pet's page`() {
        open(example = true)
        val pet = library.pets.first { it.name == "Mimi" }
        go(Page.OnePet(pet.id, 5))
        settle()
        press("Picture from 22 Dec 2026")
        settle()
        see("First snow")
        shot("67b-viewer-entry")
        press("Make it Mimi's picture")
        settle()
        tap("Use it")
        waitFor("another picture") { library.pet(pet.id)!!.photo != pet.photo }
        tap("Undo")
        waitFor("the old one") { library.pet(pet.id)!!.photo == pet.photo }
        tap("First snow", all = true)
        see("Did not want to come in again")
        press("Back")
        // pushed down it closes
        rule.onRoot().performTouchInput { swipeDown(startY = 500f, endY = 1700f) }
        rule.waitForIdle()
        assertEquals(Page.OnePet(pet.id, 5), shell.nav.top.page)
    }

    @Test fun `a handle leads through the years`() {
        runBlocking {
            app.repo.load()
            val pet = app.repo.save(Pet(name = "Mimi"))
            for (i in 0L..150L) app.repo.save(Entry(kind = Kind.NOTE, title = "Day $i", date = LocalDate.of(2026, 12, 20).minusDays(i * 5)), listOf(pet), emptyList())
        }
        open(example = false, Page.Diary)
        settle()
        see("Day 0")
        rule.onRoot().performTouchInput { swipeUp(startY = 1800f, endY = 1500f) }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { down(Offset(width - 30f, 310f)) }
        // a finger that rests on it for long does not lose it
        rule.mainClock.advanceTimeBy(5000)
        for (i in 1..20) rule.onRoot().performTouchInput { moveBy(Offset(0f, 60f)) }
        rule.waitForIdle()
        shot("22b-handle")
        val month = rule.onAllNodes(hasText("2025", substring = true)).fetchSemanticsNodes()
        assertTrue("it is far down in the years", month.isNotEmpty())
        rule.onRoot().performTouchInput { up() }
    }

    @Test fun `the page stays until the finger that leads back is lifted`() {
        open(example = true)
        go(Page.OnePet(library.pets.first { it.name == "Rex" }.id))
        val back = rule.activity.onBackPressedDispatcher
        fun drag(to: Float) = rule.runOnUiThread { back.dispatchOnBackProgressed(BackEventCompat(to * 400, 800f, to, BackEventCompat.EDGE_LEFT)) }
        rule.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
        for (i in 1..8) { drag(i / 10f); rule.waitForIdle() }
        rule.onNodeWithText("Arthritis in the left hip").assertIsDisplayed()
        rule.runOnUiThread { back.dispatchOnBackCancelled() }
        rule.waitForIdle()
        assertEquals(2, shell.nav.depth)
        rule.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
        drag(0.5f)
        rule.runOnUiThread { back.onBackPressed() }
        rule.waitForIdle()
        see("To do today")
        rule.onNodeWithText("Arthritis in the left hip").assertDoesNotExist()
    }

    /** Pictures of what moves, some frames after [what]. */
    private fun film(name: String, what: () -> Unit) {
        rule.mainClock.autoAdvance = false
        what()
        rule.waitForIdle()
        for (step in listOf(3, 3, 3, 4)) {
            repeat(step) { rule.mainClock.advanceTimeByFrame() }
            if (pictures.isNotEmpty()) captureScreenRoboImage(File(pictures, "film-$name-${rule.mainClock.currentTime}.png").path)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test fun `the old page is gone at once, and the new one comes from its side`() {
        open(example = true)
        fun x(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().first().positionInRoot.x
        fun begin(what: () -> Unit): Unit = rule.runOnUiThread(what).also { rule.waitForIdle(); repeat(3) { rule.mainClock.advanceTimeByFrame() } }
        rule.mainClock.autoAdvance = false
        begin { shell.go(Page.Setup) }
        rule.onNodeWithText("To do today").assertDoesNotExist()
        val coming = x("Settings")
        rule.mainClock.advanceTimeBy(1000)
        val there = x("Settings")
        assertTrue("from the right, and not far: $coming, $there", coming > there && coming - there <= 48 * rule.density.density)
        begin { shell.back() }
        rule.onNodeWithText("Settings").assertDoesNotExist()
        val uncovered = x("To do today")
        rule.mainClock.advanceTimeBy(1000)
        assertTrue("from the left", uncovered < x("To do today"))
        rule.mainClock.autoAdvance = true
        film("1-page") { rule.runOnUiThread { shell.go(Page.Setup) } }
        film("2-tab") { rule.runOnUiThread { shell.go(Page.Diary) } }
        film("3-sheet") { rule.runOnUiThread { shell.adding = 0 } }
        film("4-sheet-out") { rule.runOnUiThread { shell.adding = null } }
        film("5-question") { rule.runOnUiThread { shell.question = Question("Really?", "Think about it.", "Yes") { } } }
        film("6-question-out") { rule.runOnUiThread { shell.question = null } }
        go(Page.Planner)
        film("7-done") { rule.onNodeWithContentDescription("Done with Nails").performClick() }
        waitFor("the entry") { library.entries.any { it.title == "Nails" } }
    }

    @Test fun `a sheet goes when it is pulled down, and not for a little`() {
        open(example = true)
        rule.runOnUiThread { shell.adding = 0 }
        rule.waitForIdle()
        val density = rule.density.density
        rule.onNodeWithText("Add").performTouchInput { swipeDown(startY = 10f, endY = 10f + 60 * density, durationMillis = 1500) }
        rule.waitForIdle()
        assertEquals(0L, shell.adding)
        rule.onNodeWithText("Add").assertIsDisplayed()
        rule.onNodeWithText("Add").performTouchInput { swipeDown(startY = 10f, endY = 10f + 220 * density, durationMillis = 1500) }
        rule.waitForIdle()
        assertEquals(null, shell.adding)
        rule.onNodeWithText("Add").assertDoesNotExist()
    }

    @Test fun `the settings lead everywhere, and what is chosen counts at once`() {
        open(example = true)
        press("Settings")
        tap("Lists and start page")
        tap("Coming up", all = true)
        tap("Lately", all = true)
        tap("Compact", all = true)
        assertEquals(listOf(false, false, true), app.store.settings.value.let { listOf(it.homeComing, it.homeLately, it.compact) })
        press("Back")
        tap("Colour, units and habits")
        tap("Planner")
        press("Purple")
        assertEquals(Start.PLANNER to 4, app.store.settings.value.let { it.start to it.hue })
        press("Back")
        tap("Vets and contacts")
        see("Animal clinic")
        press("Back")
        tap("Dark")
        assertEquals(Theme.DARK, app.store.settings.value.theme)
        press("Back")
        see("To do today")
        rule.onNodeWithText("Coming up").assertDoesNotExist()
        rule.onNodeWithText("Lately").assertDoesNotExist()
        see("Running low")
        go(Page.Diary)
        settle()
        see("First snow")
        rule.onNodeWithText("Did not want to come in again").assertDoesNotExist()
        shot("22c-diary-compact")
    }

    @Test fun `a second tap on back does not close the page below as well`() {
        open(example = true)
        go(Page.OnePet(library.pets.first { it.name == "Rex" }.id))
        go(Page.OneEntry(library.entries.first { it.title == "Limping" }.id))
        assertEquals(3, shell.nav.depth)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.advanceTimeBy(64)
        rule.onRoot().performTouchInput { click(Offset(70f, 80f)) }
        rule.mainClock.advanceTimeBy(64)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(2, shell.nav.depth)
    }

    @Test fun `a page comes in many small steps`() {
        open(example = true)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { shell.go(Page.Setup) }
        val way = mutableListOf<Float>()
        repeat(30) {
            rule.mainClock.advanceTimeByFrame()
            rule.onAllNodesWithText("Settings").fetchSemanticsNodes().firstOrNull()?.let { way += it.positionInRoot.x }
        }
        rule.mainClock.autoAdvance = true
        println("DRAW the way of a page: ${way.map { it.toInt() }}")
        assertEquals("never back", way.sortedDescending(), way)
        assertTrue("it is seen on its way: $way", way.distinct().size > 8)
        rule.waitForIdle()
        assertEquals("and it arrives", way.last(), rule.onNodeWithText("Settings").fetchSemanticsNode().positionInRoot.x)
    }

    @Test fun `the diary does not stay with a pet that is gone`() {
        open(example = true, Page.Diary)
        val hoppel = library.pets.first { it.name == "Hoppel" }.id
        settle()
        rule.onNode(hasText("Hoppel") and hasClickAction()).performClick()
        see("Nothing found")
        rule.runOnUiThread { shell.run { app.repo.removePet(hoppel) } }
        waitFor("it to go") { library.pet(hoppel) == null }
        see("First snow")
    }

    @Test fun `every letter in a plan counts as typed`() {
        open(example = true)
        go(Page.PlanForm(Kind.MEDICINE, library.plans.first { it.title == "Meloxicam" }.id))
        type("Taken each time", "2")
        press("Back")
        see("Discard what you typed?")
        tap("Discard")
        see("To do today")
        // and what nobody has touched does not
        go(Page.PlanForm(Kind.MEDICINE, library.plans.first { it.title == "Meloxicam" }.id))
        press("Back")
        see("To do today")
    }

    @Test fun `the search is where it was when one comes back from an entry`() {
        runBlocking {
            app.repo.load()
            val pet = app.repo.save(Pet(name = "Mimi"))
            for (i in 0L..150L) app.repo.save(Entry(kind = Kind.NOTE, title = "Walk $i", date = LocalDate.of(2026, 12, 20).minusDays(i)), listOf(pet), emptyList())
        }
        open(example = false)
        press("Search")
        rule.onNode(hasSetTextAction()).performTextInput("walk")
        see("151 entries")
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onLast().performScrollToIndex(80)
        rule.waitForIdle()
        val seen = rule.onAllNodes(hasText("Walk", substring = true) and hasClickAction()).fetchSemanticsNodes().size
        assertTrue(seen > 0)
        rule.onNodeWithText("Walk 0").assertDoesNotExist()
        rule.onNode(hasText("Walk 77") and hasClickAction()).performClick()
        rule.waitForIdle()
        press("Back")
        settle()
        see("Walk 77")
        rule.onNodeWithText("Walk 0").assertDoesNotExist()
    }

    @Test fun `pets in the order one likes`() {
        open(example = true, Page.Pets)
        tap("Order")
        press("Move Hoppel up")
        waitFor("the order") { library.pets.map { it.name }.take(3) == listOf("Mimi", "Hoppel", "Rex") }
        shot("26-order")
    }

    @Test fun `food for two, and a new package`() {
        open(example = true, Page.FoodForm())
        type("Name", "Crunchies")
        rule.onNode(hasText("Mimi") and hasClickAction()).performScrollTo().performClick()
        type("Grams a day", "50")
        type("Grams in a package", "1500")
        tap("One full package is there")
        shot("16-food-form")
        tap("Save")
        waitFor("the food") { library.foods.any { it.name == "Crunchies" } }
        val food = library.foods.first { it.name == "Crunchies" }
        assertEquals(listOf(1500.0, 1500.0, LocalDate.of(2026, 12, 25)), listOf(food.pack, food.stock, food.stockDay))
        assertEquals(50.0, library.diets.first { it.foodId == food.id }.perDay)
    }

    /** Shares a picture as another app does, and says what it is about. */
    private fun share(what: String) {
        val picture = app.files.file(library.attachments.first { it.isImage }.file)
        rule.runOnUiThread { shell.run { shell.receive(listOf(Uri.fromFile(picture))) } }
        waitFor("the sheet") { shell.adding != null }
        settle()
        tap(what)
        settle()
        rule.onAllNodesWithContentDescription("Remove picture").assertCountEquals(1)
    }

    @Test fun `a picture for a new food, a reminder and a question`() {
        open(example = true)
        share("What it gets, and how long it lasts")
        type("Name", "Crunchies")
        shot("16b-food-picture")
        tap("Save")
        waitFor("the food") { library.foods.any { f -> f.name == "Crunchies" && library.files(Owner.FOOD, f.id).size == 1 } }
        share("Appointment or reminder")
        tap("Rex")
        tap("Care")
        type("What", "Brush")
        tap("Save")
        waitFor("the plan") { library.plans.any { p -> p.title == "Brush" && library.files(Owner.PLAN, p.id).size == 1 } }
        share("Question for the vet")
        tap("Rex")
        type("What do you want to ask", "What is this spot?")
        tap("Save")
        waitFor("the question") { library.questions.any { q -> q.text == "What is this spot?" && library.files(Owner.QUESTION, q.id).size == 1 } }
        go(Page.EntryForm(Kind.VET, petId = library.pets.first { it.name == "Rex" }.id))
        rule.onNodeWithText("What is this spot?").performScrollTo()
        shot("93b-question-picture")

        // from the page of a plan to its picture and back, and out of its form again
        val plan = library.plans.first { it.title == "Brush" }
        go(Page.OnePlan(plan.id))
        shot("60b-plan-picture")
        press("Picture")
        assertTrue(shell.nav.top.page is Page.Viewer)
        press("Back")
        go(Page.PlanForm(plan.kind, plan.id))
        // below the edge: scrolling to it would move only the line of pictures
        rule.onNodeWithContentDescription("Remove picture").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        press("Back")
        see("Discard what you typed?")
        tap("Keep writing")
        tap("Save")
        waitFor("no picture") { library.files(Owner.PLAN, plan.id).isEmpty() }
    }

    @Test fun `small amounts of food stay as they were typed`() {
        open(example = true, Page.FoodForm())
        type("Name", "Seeds")
        rule.onNode(hasText("Hoppel") and hasClickAction()).performScrollTo().performClick()
        type("Grams a day", "2,25")
        type("Grams in a package", "85,5")
        type("Kilocalories in 100 g", "345,25")
        tap("Save")
        waitFor("the food") { library.foods.any { it.name == "Seeds" } }
        val food = library.foods.first { it.name == "Seeds" }
        go(Page.FoodForm(food.id))
        type("Notes", "from the market")
        tap("Save")
        waitFor("the note") { library.food(food.id)!!.note == "from the market" }
        assertEquals(food.copy(note = "from the market"), library.food(food.id))
        assertEquals(listOf(85.5, 345.25, 2.25), listOf(food.pack, food.kcal, library.diets.first { it.foodId == food.id }.perDay))
        go(Page.Foods)
        see("Hoppel 2,3 g a day")
    }

    @Test fun `a question that asks for a word is answered with the keyboard alone`() {
        open(example = true)
        var answer = ""
        rule.runOnUiThread { shell.question = Question("First", "", "Next", field = "A word") { shell.question = Question("Second", "", "Next", field = "Another") { answer = it } } }
        rule.waitForIdle()
        fun field(name: String) = rule.onNode(hasSetTextAction() and hasContentDescription(name))
        field("A word").assertIsFocused()
        // nothing typed, nothing answered
        field("A word").performImeAction()
        rule.waitForIdle()
        field("A word").performTextInput("one")
        field("A word").performImeAction()
        rule.waitForIdle()
        field("Another").assertIsFocused()
        field("Another").performTextInput("two")
        field("Another").performImeAction()
        rule.waitForIdle()
        assertEquals("two", answer)
        assertEquals(null, shell.question)
    }

    @Test fun `the licences and the way to the source code`() {
        open(example = false, Page.About)
        for (title in listOf("noteket", "Apache License 2.0", "ThreeTenBp", "Lucide")) assertTrue(title, words.licences.any { title in it.title && it.text.length > 500 })
        tap("Source code")
        val order = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW to "https://github.com/RayvenClaw/noteket", order.action to order.dataString)
        go(Page.OneLicence(words.licences.indexOfFirst { "ThreeTenBp" in it.title })); see("Stephen Colebourne")
    }

    @Test fun `every page, light`() = pages("")

    @Test fun `every page, dark`() {
        app.store.settings { it.copy(theme = Theme.DARK) }
        pages("-dark")
    }

    @Test fun `what lies over a page, dark`() {
        app.store.settings { it.copy(theme = Theme.DARK) }
        open(example = true, Page.PlanForm(Kind.CARE))
        tap("Rex")
        tap("Nails")
        rule.onNodeWithContentDescription("Day").performScrollTo().performClick()
        shot("17-day-dark")
        tap("Cancel")
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick()
        shot("18-time-dark")
        press("7 o'clock")
        shot("18b-minutes-dark")
        tap("Cancel")
        press("Back")
        see("Discard what you typed?")
        shot("14-discard-dark")
        tap("Discard")
        go(Page.PetForm(library.pets.first { it.name == "Rex" }.id))
        press("Move the picture")
        settle()
        see("Move and enlarge")
        shot("29-crop-dark")
        // the phone is light: its clock and its battery would be dark on dark
        val window = ShadowDialog.getLatestDialog().window!!
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals(false to false, bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars)
        tap("Cancel")
        go(Page.OneEntry(library.entries.first { it.title == "Limping" }.id))
        press("Delete")
        waitFor("it to go") { library.entries.none { it.title == "Limping" } }
        see("Undo")
        shot("15c-deleted-dark")
        go(Page.TrashPage)
        see("Rex: Limping")
        shot("73-trash-dark")
        go(Page.Home)
        press("Search")
        rule.onNode(hasSetTextAction()).performTextInput("huber")
        see("Contacts")
        shot("15b-search-all-dark")
    }

    @Test fun `the first page and the lock, dark`() {
        app.store.settings { it.copy(theme = Theme.DARK) }
        open(example = false)
        see("Who lives with you?")
        shot("00-welcome-dark")
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        app.store.memory { it.copy(lock = true) }
        rule.runOnUiThread { app.lock.leave(); SystemClock.sleep(30_000); app.lock.come() }
        see("Locked")
        shot("74-locked-dark")
    }

    @Test fun `every page with large letters on a small phone`() {
        RuntimeEnvironment.setQualifiers("w340dp-h640dp-xhdpi")
        RuntimeEnvironment.setFontScale(1.6f)
        pages("-large")
        go(Page.PlanForm(Kind.CARE))
        rule.onNodeWithContentDescription("Day").performScrollTo().performClick()
        shot("17-day-large")
        press("Next month")
        press("Sunday, 31 Jan 2027")
        tap("Choose")
        rule.onNodeWithContentDescription("Time").performScrollTo().performClick()
        shot("18-time-large")
        press("14 o'clock")
        shot("18b-minutes-large")
        tap("Choose")
        see("31 Jan")
    }

    @Test @Config(sdk = [29]) fun `every page on Android 10`() = pages("-android10")

    @Test fun `every page on a phone on its side`() {
        RuntimeEnvironment.setQualifiers("w760dp-h340dp-land-xhdpi")
        pages("-side")
        go(Page.PlanForm(Kind.CARE))
        rule.onNodeWithContentDescription("Day").performScrollTo().performClick()
        shot("17-day-side")
        tap("Choose")
    }

    @Test fun `every page on the smallest phone`() {
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xhdpi")
        RuntimeEnvironment.setFontScale(1.5f)
        pages("-small")
    }

    @Test fun `a question for the vet, from the thought to the answer`() {
        open(example = true)
        val rex = library.pets.first { it.name == "Rex" }.id
        press("Add")
        tap("Question for the vet")
        tap("Save")
        see("Choose for whom it is.")
        tap("Rex")
        tap("Save")
        see("Write the question first.")
        type("What do you want to ask", "Does he need another X-ray?")
        shot("90-question")
        tap("Save")
        waitFor("the question") { library.questions.size == 4 }
        see("Saved for the next visit")
        // not yet the day of the visit
        rule.onNodeWithText("Ask the vet").assertDoesNotExist()
        val plan = library.plans.first { it.title == "Check-up" }
        go(Page.OnePlan(plan.id))
        rule.onNodeWithText("Does he need another X-ray?").performScrollTo()
        shot("91-question-plan")
        runBlocking { app.repo.save(plan.copy(due = LocalDate.of(2026, 12, 25)), listOf(rex)) }
        go(Page.Home)
        rule.onNodeWithText("Does he need another X-ray?").performScrollTo()
        see("Ask the vet")
        shot("92-question-today")
        // one is answered on the spot, one in the form of the visit, and one not at all
        tap("Does he need another X-ray?")
        type("What the vet said", "Not now")
        tap("Save")
        waitFor("the answer") { library.questions.any { it.answer == "Not now" && it.entryId == null } }
        go(Page.EntryForm(Kind.VET, petId = rex, planId = plan.id))
        see("Your questions")
        rule.onNodeWithText("Not now").assertExists()
        rule.onAllNodes(hasSetTextAction() and hasContentDescription("Answer")).assertCountEquals(3)
        rule.onAllNodes(hasSetTextAction() and hasContentDescription("Answer"))[0].performScrollTo().performTextReplacement("Yes, but shorter walks")
        shot("93-question-visit")
        press("Back")
        see("Discard what you typed?")
        tap("Keep writing")
        tap("Save")
        waitFor("the visit") { library.entries.any { it.planId == plan.id } }
        val visit = library.entries.first { it.planId == plan.id }.id
        assertEquals(setOf("Not now", "Yes, but shorter walks"), library.questions.filter { it.entryId == visit }.map { it.answer }.toSet())
        assertEquals(1, library.questions.count { it.open })
        go(Page.OneEntry(visit))
        see("What you asked")
        shot("94-question-answered")
        go(Page.OnePet(rex, 3))
        rule.onNodeWithText("2 answers so far").performScrollTo()
        shot("95-question-health")
        tap("2 answers so far")
        see("Yes, but shorter walks")
        shot("96-answers")
        tap("Not now", all = true)
        press("Delete the question")
        waitFor("it to be gone") { library.questions.size == 3 }
        tap("Undo")
        waitFor("it to be back") { library.questions.size == 4 }
    }

    @Test fun `each colour, light and dark`() {
        open(example = true)
        settle()
        for (theme in listOf(Theme.LIGHT, Theme.DARK)) for ((hue, name) in Look.HUES.withIndex()) {
            app.store.settings { it.copy(theme = theme, hue = hue) }
            shot("80-${theme.name.lowercase()}-$hue-${name.lowercase()}")
        }
    }

    @Test fun `the plus sign adds for whom and when one looks at`() {
        open(example = true, Page.Planner)
        rule.onNode(hasText("Rex") and isToggleable()).performClick()
        tap("Calendar")
        press("28 Dec 2026, something to do")
        press("Add")
        see("Add for Rex on Mon 28 Dec")
        // nothing can have happened on a day that is still to come
        rule.onAllNodes(hasText("Symptom")).assertCountEquals(0)
        shot("24c-add-ahead")
        tap("Appointment or reminder")
        see("28 Dec 2026")
        press("Back")
        go(Page.Home)
        press("Add")
        rule.onNodeWithText("Add").assertIsDisplayed()
    }

    @Test fun `an opened entry is pushed aside for the next one`() {
        open(example = true, Page.Diary)
        settle()
        fun title() = (shell.nav.top.page as Page.OneEntry).id
        val ids = library.entries.map { it.id }
        go(Page.OneEntry(ids[1]))
        fun push(from: Float, to: Float, millis: Long = 800) {
            rule.onRoot().performTouchInput { swipe(Offset(width * from, height * 0.4f), Offset(width * to, height * 0.4f), millis) }
            settle()
        }
        push(0.5f, 0.4f)
        assertEquals("a little is not enough", ids[1], title())
        push(0.8f, 0.2f)
        assertEquals(ids[2], title())
        push(0.5f, 0.68f, millis = 120)
        assertEquals("thrown", ids[1], title())
        press("Previous one")
        settle()
        assertEquals(ids[0], title())
        rule.onNodeWithContentDescription("Previous one").assertIsNotEnabled()
        press("Next one")
        settle()
        assertEquals(ids[1], title())
        assertEquals("they take the place of each other", 3, shell.nav.depth)
    }

    @Test fun `the start page in the order one likes`() {
        open(example = true, Page.Lists)
        tap("Change the order")
        press("Move To do today up")
        shot("77b-order")
        assertEquals(listOf("TODAY", "PETS", "LOW", "WEIGHT", "COMING"), app.store.settings.value.homeOrder)
        // what a newer version has besides stands at the end, and what it does not know is left out
        assertEquals(listOf(HomePart.COMING, HomePart.PETS, HomePart.TODAY, HomePart.LOW, HomePart.WEIGHT), Settings(homeOrder = listOf("COMING", "SOMETHING")).homeParts())
        tap("Done")
        see("Running low")
    }

    /** Nothing may crash, and each page says what it should. */
    private fun pages(suffix: String) {
        open(example = true)
        settle()
        see("To do today")
        shot("20-home$suffix")
        rule.runOnUiThread { shell.adding = 0 }
        shot("21-add$suffix")
        rule.runOnUiThread { shell.adding = null }
        go(Page.Diary); see("December 2026"); shot("22-diary$suffix")
        go(Page.Planner); see("Overdue"); shot("23-planner$suffix")
        tap("Calendar"); shot("24-calendar$suffix")
        go(Page.Pets); see("Remembered"); shot("25-pets$suffix")
        val mimi = library.pets.first { it.name == "Mimi" }.id
        val rex = library.pets.first { it.name == "Rex" }.id
        for ((i, name) in listOf("overview", "diary", "weight", "health", "food", "pictures").withIndex()) {
            go(Page.OnePet(if (i == 2) rex else mimi, i)); shot("3$i-pet-$name$suffix")
        }
        go(Page.OnePet(rex)); shot("36-pet-rex$suffix")
        go(Page.PetForm(mimi)); shot("37-pet-form$suffix")
        go(Page.OneEntry(library.entries.first { it.title == "First snow" }.id)); shot("40-entry$suffix")
        go(Page.OneEntry(library.entries.first { it.title == "Limping" }.id)); rule.onNodeWithContentDescription("It is gone").assertIsDisplayed(); shot("41-symptom$suffix")
        for (kind in Kind.entries) { go(Page.EntryForm(kind, petId = mimi)); shot("5${('a' + kind.ordinal)}-form-${kind.name.lowercase()}$suffix") }
        go(Page.OnePlan(library.plans.first { it.title == "Meloxicam" }.id)); see("every hour until"); shot("60-plan$suffix")
        go(Page.PlanForm(Kind.VET)); shot("61-plan-form$suffix")
        go(Page.Foods); see("runs out"); shot("62-foods$suffix")
        go(Page.Vets); see("Animal clinic"); shot("63-vets$suffix")
        go(Page.VetForm(library.vets.first().id)); shot("64-vet$suffix")
        go(Page.Costs); see("What for"); see("a month"); shot("65-costs$suffix")
        go(Page.Report(mimi)); see("What is in it"); shot("66-report$suffix")
        go(Page.Viewer(library.attachments.map { it.file }.distinct())); shot("67-viewer$suffix")
        go(Page.Setup); see("Reminders"); shot("70-settings$suffix")
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onLast().performTouchInput { swipeUp() }
        shot("70b-settings-below$suffix")
        go(Page.Reminders); see("What has no time of its own"); shot("75-reminders$suffix")
        go(Page.Security); see("No screenshots"); shot("76-security$suffix")
        go(Page.Lists); see("Compact"); shot("77-lists$suffix")
        go(Page.Taste); see("Accent colour"); shot("78-taste$suffix")
        go(Page.BackupPage); see("By itself"); shot("71-backup$suffix")
        go(Page.About); see("Only on this phone"); shot("72-about$suffix")
        go(Page.OneLicence(0)); see("GNU GENERAL PUBLIC LICENSE"); shot("79-licence$suffix")
        // and all the way back
        while (shell.nav.depth > 1) { rule.runOnUiThread { shell.back() }; rule.waitForIdle() }
        see("To do today")
    }
}
