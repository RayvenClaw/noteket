package at.linuxio.noteket.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.linuxio.noteket.logic.minute
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.phone.millis
import kotlinx.coroutines.delay

/** Everything on the screen. */
@Composable
fun Frame(shell: Shell) {
    val settings by shell.app.store.settings.collectAsState()
    val library by shell.repo.library.collectAsState()
    var now by remember { mutableStateOf(shell.clock()) }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(shell) {
        while (true) {
            now = shell.clock().minute()
            delay(60_000L - millis() % 60_000)
        }
    }
    // it may be another day by now, or something was changed in the phone's settings
    LifecycleResumeEffect(shell) {
        now = shell.clock().minute()
        shell.app.reminders.look { shell.mayNotify = it }
        onPauseOrDispose { }
    }
    Themed(settings.theme.dark(isSystemInDarkTheme()), settings.hue) {
        Box(Modifier.fillMaxSize().background(look.bg)) {
            val shut by shell.app.lock.shut.collectAsState()
            val all = library
            // what is being typed is still there after it was opened again
            if (!shut && all != null) holder.SaveableStateProvider("app") { CompositionLocalProvider(LocalShell provides shell, LocalSettings provides settings, LocalLibrary provides all, LocalNow provides now) {
                Pages(shell.nav)
                AddSheet()
                ToastLine(Modifier.align(Alignment.BottomCenter))
                Ask(shell.question) { shell.question = null }
            } }
            // shuts at once, and opens gently
            val lock = rememberWay(shut, come = 0)
            if (shut || lock.seen) Box(Modifier.graphicsLayer { alpha = if (shut) 1f else lock.at }.then(if (shut) Modifier else Modifier.deaf())) { LockedPage(shell.app.lock) }
        }
    }
}

@Composable
private fun Pages(nav: Nav) {
    val holder = rememberSaveableStateHolder()
    var known by remember { mutableStateOf(nav.spots.map { it.key }) }
    LaunchedEffect(nav.spots.toList()) {
        val keys = nav.spots.map { it.key }
        // what is gone need not be remembered; the tabs are never gone
        known.filter { it !in keys && it.all(Char::isDigit) }.forEach(holder::removeState)
        known = keys
    }
    val top = nav.top
    val turner = rememberTurn(top.key, top.depth)
    val main = top.page is Page.Tab
    // Asked here and not with BoxWithConstraints: what lies in that is composed only when it is measured, later than the turner
    // is told, and the old page was seen where the new one begins.
    val window = LocalWindowInfo.current.containerDpSize
    // a phone on its side has no height to give away
    val side = window.width > window.height && window.height < 560.dp
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))) {
        val tabs = main && (side || !typing)
        val bar = rememberWay(tabs, Motion.STATE)
        // the page has its place at once, whatever the bar still does
        val bottom = if (tabs && !side) WindowInsets.navigationBars.add(WindowInsets(bottom = 84.dp)) else WindowInsets.navigationBars.union(WindowInsets.ime)
        BackHandler(nav.depth > 1) { nav.back() }
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .windowInsetsPadding(bottom.only(WindowInsetsSides.Bottom)).padding(start = if (main && side) 96.dp else 0.dp).fades(tabs && !side).turns(turner)
                // a second tap on "Back" or "Delete" was meant for the page that is gone, and must not count for the one below
                .then(if (turner.uncovers) Modifier.deaf() else Modifier),
        ) {
            key(top.key) {
                holder.SaveableStateProvider(top.key) {
                    Box(Modifier.fillMaxSize().background(look.bg), Alignment.TopCenter) {
                        Box(Modifier.fillMaxSize().widthIn(max = 720.dp)) { CompositionLocalProvider(LocalSpot provides top) { Content(top.page) } }
                    }
                }
            }
        }
        if (tabs || bar.seen) {
            if (side) Box(Modifier.align(Alignment.CenterStart).graphicsLayer { translationX = -size.width * (1 - bar.at) }) { SideBar(nav) }
            else Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = size.height * (1 - bar.at) }) { TabBar(nav) }
        }
    }
}

/** The lower end of a page goes over into the ground: more of it lies below. */
@Composable
private fun Modifier.fades(on: Boolean): Modifier {
    if (!on) return this
    val ground = look.bg
    return drawWithCache {
        val high = 20.dp.toPx()
        val brush = Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), size.height - high, size.height)
        onDrawWithContent {
            drawContent()
            drawRect(brush, Offset(0f, size.height - high), Size(size.width, high))
        }
    }
}

@Composable
private fun Content(page: Page) = when (page) {
    Page.Home -> HomePage()
    Page.Diary -> DiaryPage()
    Page.Planner -> PlannerPage()
    Page.Pets -> PetsPage()
    is Page.OnePet -> PetPage(page.id, page.tab)
    is Page.PetForm -> PetForm(page.id)
    is Page.OneEntry -> EntryPage(page.id)
    is Page.EntryForm -> EntryForm(page)
    is Page.OnePlan -> PlanPage(page.id)
    is Page.PlanForm -> PlanForm(page)
    is Page.QuestionForm -> QuestionForm(page.id, page.petId)
    is Page.Answers -> AnswersPage(page.petId)
    Page.Foods -> FoodsPage()
    is Page.FoodForm -> FoodForm(page.id, page.petId)
    Page.Vets -> VetsPage()
    is Page.VetForm -> VetForm(page.id)
    Page.Costs -> CostsPage()
    is Page.Report -> ReportPage(page.petId)
    is Page.Viewer -> ViewerPage(page.files, page.at)
    Page.Setup -> SetupPage()
    Page.BackupPage -> BackupPage()
    Page.Reminders -> RemindersPage()
    Page.Security -> SecurityPage()
    Page.Lists -> ListsPage()
    Page.Taste -> TastePage()
    Page.About -> AboutPage()
    is Page.OneLicence -> LicencePage(page.at)
    Page.TrashPage -> TrashPage()
}

/** What this page was about has been deleted on a page further up: there is nothing to see, and it closes by itself. */
@Composable
fun Gone() {
    val shell = shell
    val here = spot
    LaunchedEffect(here) { shell.leave(here) }
}

/** How much is to be done: it stands at the planner's sign. */
@Composable
private fun open(): Int {
    val library = library
    val now = now
    return remember(library, now) { library.plans.count { (it.overdue(now) || it.open && it.due <= now.toLocalDate()) && library.pet(it.petId)?.present == true } }
}

/** The four main pages, and between them what adds something: near the thumb, above everything that scrolls. */
@Composable
private fun TabBar(nav: Nav) = Row(
    Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(start = Sizes.edge, end = Sizes.edge, bottom = 8.dp).widthIn(max = 520.dp).fillMaxWidth().height(68.dp)
        .floats(Shapes.bar, look.shadow, 3.dp, 16.dp).background(look.surface, Shapes.bar).pointerInput(Unit) { }.padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val place = Modifier.weight(1f).fillMaxHeight()
    TabButton(Icons.Home, "Home", Page.Home, nav, place)
    TabButton(Icons.Note, "Diary", Page.Diary, nav, place)
    Box(place, Alignment.Center) { AddButton() }
    TabButton(Icons.Calendar, "Planner", Page.Planner, nav, place, open())
    TabButton(Icons.Paw, "Pets", Page.Pets, nav, place)
}

/** The same at the left, for a phone on its side. */
@Composable
private fun SideBar(nav: Nav) = Column(
    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)).padding(start = 8.dp, top = 8.dp, bottom = 8.dp).width(80.dp).fillMaxHeight()
        .floats(Shapes.bar, look.shadow, 3.dp, 16.dp).background(look.surface, Shapes.bar).pointerInput(Unit) { }.padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val place = Modifier.weight(1f).fillMaxWidth()
    TabButton(Icons.Home, "Home", Page.Home, nav, place)
    TabButton(Icons.Note, "Diary", Page.Diary, nav, place)
    AddButton()
    TabButton(Icons.Calendar, "Planner", Page.Planner, nav, place, open())
    TabButton(Icons.Paw, "Pets", Page.Pets, nav, place)
}

@Composable
private fun AddButton() {
    val shell = shell
    Box(
        Modifier.size(50.dp).tap(RoundedCornerShape(17.dp), look.accent, look.accent.darker()) { shell.add(shell.addFor, shell.addOn) }.semantics { contentDescription = "Add" }, Alignment.Center,
    ) { Pic(Icons.Plus, look.onAccent, 26.dp) }
}

@Composable
private fun TabButton(icon: ImageVector, text: String, page: Page.Tab, nav: Nav, modifier: Modifier, badge: Int = 0) {
    val current = nav.top.page == page
    val wide by animateDpAsState(if (current) 24.dp else 0.dp, tween(Motion.STATE, easing = Motion.rest), label = "wide")
    Column(
        modifier.padding(vertical = 4.dp).tap(Shapes.radius, role = Role.Tab) { nav.choose(page) }.semantics { selected = current },
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Box {
            Pic(icon, eased(if (current) look.accent else look.muted))
            if (badge > 0) Bubble("$badge", Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-6).dp), open = true, style = Type.tag.atMost(12.dp))
        }
        Text(text, color = if (current) look.accentText else look.muted, style = Type.tag.atMost(12.dp).copy(fontWeight = if (current) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        // it always has its place
        Box(Modifier.size(24.dp, 3.dp), Alignment.Center) { Box(Modifier.size(wide, 3.dp).background(look.accent, CircleShape)) }
    }
}

/** A message at the lower edge, for a few seconds. */
@Composable
private fun ToastLine(modifier: Modifier) {
    val shell = shell
    val toast = shell.toast
    var last by remember { mutableStateOf(toast) }
    if (toast != null) last = toast
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(if (toast.action != null) 8000 else 5000)
            if (shell.toast === toast) shell.toast = null
        }
    }
    val way = rememberWay(toast != null, Motion.STATE)
    val shown = last ?: return
    if (toast != null || way.seen) Box(
        modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)).padding(start = 12.dp, end = 12.dp, bottom = 88.dp)
            .graphicsLayer { translationY = (1 - way.at) * 16.dp.toPx(); alpha = way.at; compositingStrategy = CompositingStrategy.ModulateAlpha },
    ) {
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().floats(Shapes.radius, look.shadow, 2.dp, 8.dp).background(look.text, Shapes.radius).heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, end = 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(shown.text, Modifier.weight(1f).padding(vertical = 12.dp), look.bg, style = Type.tab)
            if (shown.action != null) Box(
                Modifier.heightIn(min = 40.dp).tap(Shapes.small, down = look.bg.copy(alpha = 0.15f), ground = look.bg.copy(alpha = 0f)) { if (toast != null) { shell.toast = null; shown.onAction() } }.padding(horizontal = 12.dp), Alignment.Center,
            ) { Text(shown.action, color = look.toastAction, style = Type.tab.copy(fontWeight = FontWeight.Bold)) }
        }
    }
}

/** A question. */
@Composable
private fun Ask(asked: Question?, onClose: () -> Unit) = Over(asked, asked?.title.orEmpty(), onClose) { question ->
    var text by remember(question) { mutableStateOf("") }
    val yes = {
        onClose()
        question.onYes(text)
    }
    Column(
        Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(Shapes.dialog).background(look.surface).verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text(question.title, Modifier.semantics { heading() }, look.text, style = Type.title)
        if (question.text.isNotEmpty()) Muted(question.text)
        // one is here to type; and each question has a field of its own, also one that comes right after another
        if (question.field != null) key(question) { Field(text, { text = it }, question.field, typed = question.typed, last = true, now = true, onDone = { if (text.isNotBlank()) yes() }) }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
            Button(question.no, Modifier.weight(1f)) { onClose() }
            Button(question.yes, Modifier.weight(1f), primary = !question.danger, danger = question.danger, enabled = question.field == null || text.isNotBlank(), onClick = yes)
        }
    }
}

/** The same bar on top of the four main pages. */
@Composable
fun MainBar(title: String, search: Boolean = true) = Column(Modifier.fillMaxWidth().background(look.bg)) {
    val shell = shell
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 18.dp, end = Sizes.edge), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, look.text, style = Type.main.atMost(30.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (search && library.pets.isNotEmpty()) IconButton(Icons.Search, "Search") { shell.search() }
        IconButton(Icons.Gear, "Settings") { shell.go(Page.Setup) }
    }
    BusyLine()
}

/** The search looks everywhere, and shows what it finds in the diary. */
fun Shell.search() {
    searching = true
    go(Page.Diary)
}
