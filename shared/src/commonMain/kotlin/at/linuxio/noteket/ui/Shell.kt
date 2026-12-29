package at.linuxio.noteket.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import at.linuxio.noteket.Core
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.Start
import at.linuxio.noteket.data.Undo
import at.linuxio.noteket.data.databaseTrouble
import at.linuxio.noteket.logic.SearchIndex
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.phone.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Page {
    /** One of the four at the lower edge. */
    @Serializable sealed interface Tab : Page

    @Serializable data object Home : Tab
    @Serializable data object Diary : Tab
    @Serializable data object Planner : Tab
    @Serializable data object Pets : Tab

    @Serializable data class OnePet(val id: Long, val tab: Int = 0) : Page
    @Serializable data class PetForm(val id: Long = 0) : Page
    @Serializable data class OneEntry(val id: Long) : Page
    @Serializable data class EntryForm(val kind: Kind, val id: Long = 0, val petId: Long = 0, val planId: Long = 0, /** The day it was, if it was chosen before. */ val day: String = "", /** Another entry to begin with. */ val like: Long = 0) : Page
    @Serializable data class OnePlan(val id: Long) : Page
    @Serializable data class PlanForm(val kind: Kind, val id: Long = 0, val petId: Long = 0, val day: String = "") : Page
    @Serializable data class QuestionForm(val id: Long = 0, val petId: Long = 0) : Page
    /** What the vet has answered. */
    @Serializable data class Answers(val petId: Long) : Page
    @Serializable data object Foods : Page
    @Serializable data class FoodForm(val id: Long = 0, val petId: Long = 0) : Page
    @Serializable data object Vets : Page
    @Serializable data class VetForm(val id: Long = 0) : Page
    @Serializable data object Costs : Page
    @Serializable data class Report(val petId: Long = 0) : Page
    @Serializable data class Viewer(val files: List<String>, val at: Int = 0) : Page
    @Serializable data object Setup : Page
    @Serializable data object BackupPage : Page
    @Serializable data object Reminders : Page
    @Serializable data object Security : Page
    @Serializable data object Lists : Page
    @Serializable data object Taste : Page
    @Serializable data object About : Page
    @Serializable data class OneLicence(val at: Int) : Page
    @Serializable data object TrashPage : Page
}

/** A page where it lies. The key belongs to what the page remembers, e.g. how far it was scrolled. */
@Serializable
data class Spot(val page: Page, val key: String, val depth: Int = 0)

/** The pages that lie on each other. Home is always the lowest. */
@Stable
class Nav(spots: List<Spot> = listOf(spot(Page.Home, 0, 0))) {
    private val stack = mutableStateListOf<Spot>().apply { addAll(spots) }
    // after the phone has ended the app the pages come back with their old keys, and no new one may be the same
    private var number = maxOf(spots.size, spots.maxOfOrNull { it.key.toIntOrNull() ?: 0 } ?: 0)
    val spots: List<Spot> get() = stack
    val top get() = stack.last()
    /** What a step back leads to. */
    val below get() = stack.getOrNull(stack.size - 2)
    val depth get() = stack.size

    /** Counts taps on the tab that is shown already: it goes back to its top. */
    var again by mutableStateOf(0)
        private set

    fun go(page: Page) {
        if (page is Page.Tab) return choose(page)
        if (page == top.page) return
        stack += spot(page, ++number, stack.size)
    }

    /** Takes the place of the page that is shown, e.g. the new pet that of its form. */
    fun swap(page: Page) {
        stack += spot(page, ++number, stack.size - 1)
        stack.removeAt(stack.size - 2)
    }

    fun choose(tab: Page.Tab) {
        if (top.page == tab) {
            again++
            return
        }
        stack.clear()
        stack += spot(Page.Home, 0, 0)
        if (tab != Page.Home) stack += spot(tab, 0, 0)
    }

    fun back(): Boolean {
        if (stack.size < 2) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    companion object {
        private fun spot(page: Page, number: Int, depth: Int) = Spot(page, if (page is Page.Tab) page.toString() else "$number", depth)
        val saver = Saver<Nav, String>({ Json.encodeToString(it.spots) }, { Nav(Json.decodeFromString<List<Spot>>(it)) })
    }
}

val Start.page: Page.Tab
    get() = when (this) {
        Start.HOME -> Page.Home
        Start.DIARY -> Page.Diary
        Start.PLANNER -> Page.Planner
        Start.PETS -> Page.Pets
    }

data class Toast(val text: String, val action: String? = null, val onAction: () -> Unit = {})

class Question(
    val title: String, val text: String, val yes: String, val no: String = "Cancel", val danger: Boolean = false,
    /** Asks for a word as well, e.g. a passphrase. */
    val field: String? = null, val typed: Typed = Typed.TEXT, val onYes: (String) -> Unit,
)

/** What every page needs to do something. */
@Stable
class Shell(val app: Core, val nav: Nav, private val scope: CoroutineScope, val clock: () -> LocalDateTime = { LocalDateTime.now() }) {
    var toast by mutableStateOf<Toast?>(null)
    var question by mutableStateOf<Question?>(null)
    /** The sheet behind the plus sign, and for which pet. */
    var adding by mutableStateOf<Long?>(null)
    /** And for which day, if one was chosen in the calendar. */
    var addingDay by mutableStateOf("")
    /** For which pet and which day the plus sign adds, as long as a page shows only those. */
    var addFor by mutableStateOf(0L)
    var addOn by mutableStateOf("")
    /** Pictures that came from another app and wait for an entry. */
    var shared by mutableStateOf<List<Attachment>>(emptyList())
    /** How many came along with them and could not be taken. */
    var unread by mutableStateOf(0)
    var searching by mutableStateOf(false)
    /** A contact that was just made, for the form it was made from. */
    var newVet by mutableStateOf<Long?>(null)
    /** Whether the phone lets the app remind; looked up again whenever the app comes back to the front. */
    var mayNotify by mutableStateOf(app.reminders.allowed())

    val repo get() = app.repo

    fun go(page: Page) = nav.go(page)
    fun back() = nav.back()

    /** Closes the page [from] a late answer to it, but never the one somebody has gone to meanwhile. */
    fun leave(from: Spot) {
        if (nav.top.key == from.key) nav.back()
    }

    /** Lists by month that were seen lately: whoever comes back to one finds it there at once, and where it was. */
    private val months = ArrayDeque<Pair<List<Entry>, Map<String, List<Entry>>>>()

    fun monthsOf(entries: List<Entry>): Map<String, List<Entry>>? = months.firstOrNull { it.first === entries }?.second

    fun keepMonths(entries: List<Entry>, by: Map<String, List<Entry>>) {
        months.addFirst(entries to by)
        while (months.size > 4) months.removeLast()
    }

    /** All texts as they were searched last: the next search needs only those that are new. */
    internal var index: SearchIndex? = null
    /** What the diary has found last. */
    internal var listed: Listed? = null
    fun say(text: String) { toast = Toast(text) }

    /** How much is being done just now. */
    private var works by mutableIntStateOf(0)
    val busy get() = works > 0

    /** Opens the sheet with everything that can be added. */
    fun add(petId: Long = 0, day: String = "") {
        addingDay = day
        adding = petId
    }

    /** Does something, and says why if it does not work. */
    fun run(work: suspend () -> Unit) = scope.launch {
        works++
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            say(e.message ?: "That did not work.")
        } catch (e: Exception) {
            // anything else is a fault of the app, and is not hidden
            say("That could not be saved: ${databaseTrouble(e) ?: throw e}")
        } finally {
            works--
        }
    }

    /** Does something that can be taken back for some seconds. */
    fun act(text: String, work: suspend () -> Undo?) = run {
        val undo = work() ?: return@run
        toast = Toast(text, "Undo") { run { undo() } }
    }

    fun tick(planId: Long, text: String) = act(text) { repo.tick(planId, clock()) }
    fun tick(planId: Long, text: String, day: LocalDate) = act(text) { repo.tick(planId, clock(), day) }
}

val LocalShell = staticCompositionLocalOf<Shell> { error("no shell") }
/** The page one is in, also while it leaves. */
val LocalSpot = staticCompositionLocalOf<Spot> { error("no page") }
val LocalLibrary = compositionLocalOf { Library() }
val LocalSettings = compositionLocalOf { Settings() }

/** The time, to the minute. */
val LocalNow = compositionLocalOf<LocalDateTime> { error("no time") }

val shell: Shell @Composable @ReadOnlyComposable get() = LocalShell.current
val spot: Spot @Composable @ReadOnlyComposable get() = LocalSpot.current
val library: Library @Composable @ReadOnlyComposable get() = LocalLibrary.current
val settings: Settings @Composable @ReadOnlyComposable get() = LocalSettings.current
val now: LocalDateTime @Composable @ReadOnlyComposable get() = LocalNow.current
val today: LocalDate @Composable @ReadOnlyComposable get() = LocalNow.current.toLocalDate()

val draftJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }

/** What is being typed: it survives a turned phone and the camera taking all the memory. */
@Composable
inline fun <reified T : Any> rememberDraft(vararg keys: Any?, crossinline initial: () -> T): MutableState<T> = rememberSaveable(
    *keys, stateSaver = Saver<T, String>({ draftJson.encodeToString(it) }, { draftJson.decodeFromString<T>(it) }),
) { mutableStateOf(initial()) }
