package at.linuxio.noteket.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
    val tabs = top.page is Page.Tab && !typing
    val bar = rememberWay(tabs, Motion.STATE)
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))) {
        // the page has its place at once, whatever the tabs still do
        val bottom = if (tabs) WindowInsets.navigationBars.add(WindowInsets(bottom = BAR + 1.dp)) else WindowInsets.navigationBars.union(WindowInsets.ime)
        BackHandler(nav.depth > 1) { nav.back() }
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .windowInsetsPadding(bottom.only(WindowInsetsSides.Bottom)).turns(turner)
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
        if (tabs || bar.seen) Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = size.height * (1 - bar.at) }) { TabBar(nav) }
    }
}

/** How high the four tabs are, without the line above them. */
private val BAR = 68.dp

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

@Composable
private fun TabBar(nav: Nav) = Column(Modifier.background(look.bar)) {
    val library = library
    val now = now
    val open = remember(library, now) { library.plans.count { (it.overdue(now) || it.open && it.due <= now.toLocalDate()) && library.pet(it.petId)?.present == true } }
    Box(Modifier.fillMaxWidth().height(1.dp).background(look.border))
    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).height(BAR)) {
        TabButton(Icons.Home, "Home", Page.Home, nav)
        TabButton(Icons.Note, "Diary", Page.Diary, nav)
        TabButton(Icons.Calendar, "Planner", Page.Planner, nav, open)
        TabButton(Icons.Paw, "Pets", Page.Pets, nav)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabButton(icon: ImageVector, text: String, page: Page.Tab, nav: Nav, badge: Int = 0) {
    val current = nav.top.page == page
    val source = remember { MutableInteractionSource() }
    val touched = source.touched()
    val wide by animateDpAsState(if (current || touched) 60.dp else 36.dp, tween(Motion.STATE, easing = Motion.rest), label = "wide")
    val ground by animateColorAsState(if (current) look.accentSoft else if (touched) look.pressed else look.accentSoft.copy(alpha = 0f), Motion.even(Motion.STATE), label = "ground")
    Column(
        Modifier.weight(1f).fillMaxHeight().clickable(source, null, role = Role.Tab) { nav.choose(page) }.semantics { selected = current }.padding(top = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp, 32.dp), Alignment.Center) {
            Box(Modifier.size(wide, 32.dp).background(ground, CircleShape))
            Pic(icon, if (current) look.accentText else look.muted)
            if (badge > 0) Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-6).dp).heightIn(min = 18.dp).widthIn(min = 18.dp).background(look.accent, CircleShape).padding(horizontal = 4.dp),
                Alignment.Center,
            ) { Text("$badge", color = look.onAccent, style = Type.tag.copy(fontWeight = FontWeight.Bold)) }
        }
        Text(text, color = if (current) look.accentText else look.muted, style = Type.tag.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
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
            delay(if (toast.action != null) 6000 else 3500)
            if (shell.toast === toast) shell.toast = null
        }
    }
    val way = rememberWay(toast != null, Motion.STATE)
    val shown = last ?: return
    if (toast != null || way.seen) Box(
        modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)).padding(start = 12.dp, end = 12.dp, bottom = 80.dp)
            .graphicsLayer { translationY = (1 - way.at) * 16.dp.toPx(); alpha = way.at; compositingStrategy = CompositingStrategy.ModulateAlpha },
    ) {
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(8.dp)).background(look.text, RoundedCornerShape(8.dp)).heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, end = 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(shown.text, Modifier.weight(1f).padding(vertical = 12.dp), look.bg, style = Type.tab.copy(fontWeight = FontWeight.Normal))
            if (shown.action != null) Box(
                Modifier.heightIn(min = 44.dp).tap(down = look.bg.copy(alpha = 0.15f), ground = look.bg.copy(alpha = 0f)) { if (toast != null) { shell.toast = null; shown.onAction() } }.padding(horizontal = 12.dp), Alignment.Center,
            ) { Text(shown.action, color = look.toastAction, style = Type.tab.copy(fontWeight = FontWeight.Bold)) }
        }
    }
}

/** A question in the middle of the screen. */
@Composable
private fun Ask(asked: Question?, onClose: () -> Unit) = Over(asked, asked?.title.orEmpty(), onClose) { question ->
    var text by remember(question) { mutableStateOf("") }
    Column(
        Modifier.padding(horizontal = 20.dp).widthIn(max = 420.dp).fillMaxWidth().background(look.bg, RoundedCornerShape(24.dp)).verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text(question.title, color = look.text, style = Type.bar.copy(fontWeight = FontWeight.SemiBold))
        if (question.text.isNotEmpty()) Muted(question.text)
        if (question.field != null) Field(text, { text = it }, question.field, typed = question.typed, last = true)
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            Button(question.no, Modifier.weight(1f)) { onClose() }
            Button(question.yes, Modifier.weight(1f), primary = !question.danger, danger = question.danger, enabled = question.field == null || text.isNotBlank()) {
                onClose()
                question.onYes(text)
            }
        }
    }
}

/** The same bar on top of the four main pages. */
@Composable
fun MainBar(title: String, note: String = "", /** What the plus sign does on this page, if not the usual. */ onAdd: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().height(60.dp).background(look.bg).padding(start = Sizes.pad, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val shell = shell
    Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(title, color = look.text, style = Type.main, maxLines = 1)
        if (note.isNotEmpty()) Text(note, color = look.muted, style = Type.bar.copy(fontWeight = FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (library.pets.isNotEmpty()) {
        IconButton(Icons.Search, "Search") { shell.searching = true; shell.go(Page.Diary) }
        IconButton(Icons.Plus, "Add") { if (onAdd != null) onAdd() else shell.adding = 0 }
    }
    IconButton(Icons.Gear, "Settings") { shell.go(Page.Setup) }
}
