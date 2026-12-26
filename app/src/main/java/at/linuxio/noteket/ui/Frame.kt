package at.linuxio.noteket.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.linuxio.noteket.logic.overdue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything on the screen. */
@Composable
fun Frame(shell: Shell) {
    val settings by shell.app.store.settings.collectAsState()
    val library by shell.repo.library.collectAsState()
    var now by remember { mutableStateOf(shell.clock()) }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(shell) {
        while (true) {
            now = shell.clock().withSecond(0).withNano(0)
            delay(60_000L - System.currentTimeMillis() % 60_000)
        }
    }
    // it may be another day by now, or something was changed in the phone's settings
    LifecycleResumeEffect(shell) {
        now = shell.clock().withSecond(0).withNano(0)
        shell.mayNotify = shell.app.notices.allowed()
        onPauseOrDispose { }
    }
    Themed(settings.theme.dark(isSystemInDarkTheme()), settings.hue) {
        Box(Modifier.fillMaxSize().background(look.bg)) {
            val shut by shell.app.lock.shut.collectAsState()
            if (shut) return@Box LockedPage()
            val all = library ?: return@Box
            // what is being typed is still there after it was opened again
            holder.SaveableStateProvider("app") { CompositionLocalProvider(LocalShell provides shell, LocalSettings provides settings, LocalLibrary provides all, LocalNow provides now) {
                Pages(shell.nav)
                AddSheet()
                ToastLine(Modifier.align(Alignment.BottomCenter))
                shell.question?.let { Ask(it) { shell.question = null } }
            } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val tab = nav.top.page is Page.Tab
    val typing = WindowInsets.isImeVisible
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))) {
        val bottom = if (tab && !typing) WindowInsets(0, 0, 0, 0) else WindowInsets.navigationBars.union(WindowInsets.ime)
        Box(
            Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .windowInsetsPadding(bottom.only(WindowInsetsSides.Bottom)),
            Alignment.TopCenter,
        ) {
            val shown = remember { SeekableTransitionState(nav.top) }
            LaunchedEffect(nav.top) { shown.come(nav.top) }
            val scope = rememberCoroutineScope()
            // the page goes along with the finger, and one sees what it uncovers
            PredictiveBackHandler(nav.depth > 1) { gesture ->
                val below = nav.below
                try {
                    gesture.collect { if (below != null) shown.seekTo(Motion.moment(it.progress * 0.6f), below) }
                    nav.back()
                } catch (e: CancellationException) {
                    scope.launch { shown.animateTo(nav.top) }
                    throw e
                }
            }
            rememberTransition(shown, "page").AnimatedContent(
                Modifier.fillMaxSize(), contentKey = { it.key },
                transitionSpec = {
                    val slide = tween<IntOffset>(Motion.COME, easing = Motion.rest)
                    when {
                        // what lies on a page goes to the side, off that page
                        targetState.depth < initialState.depth -> ContentTransform(
                            slideInHorizontally(slide) { -it / 6 } + fadeIn(tween(Motion.COME), 0.5f), slideOutHorizontally(slide) { it },
                            targetContentZIndex = targetState.depth.toFloat(), sizeTransform = null,
                        )
                        targetState.depth > initialState.depth -> ContentTransform(
                            slideInHorizontally(slide) { 130 } + fadeIn(tween(Motion.STATE), 0.35f), ExitTransition.KeepUntilTransitionsFinished,
                            targetContentZIndex = targetState.depth.toFloat(), sizeTransform = null,
                        )
                        else -> ContentTransform(slideInVertically(slide) { 36 } + fadeIn(tween(Motion.STATE), 0.35f), fadeOut(tween(1)), sizeTransform = null)
                    }
                },
                contentAlignment = Alignment.TopCenter,
            ) { spot ->
                holder.SaveableStateProvider(spot.key) {
                    // a page on its way out takes no taps any more: a second one on "Back" or "Delete" would count for the next page
                    val leaves = spot.key != nav.top.key
                    Box(Modifier.fillMaxSize().background(look.bg).then(if (leaves) Modifier.deaf() else Modifier), Alignment.TopCenter) {
                        Box(Modifier.fillMaxSize().widthIn(max = 720.dp)) { CompositionLocalProvider(LocalSpot provides spot) { Content(spot.page) } }
                    }
                }
            }
        }
        AnimatedVisibility(tab && !typing, enter = slideInVertically(tween(Motion.STATE)) { it }, exit = slideOutVertically(tween(Motion.STATE)) { it }) { TabBar(nav) }
    }
}

private fun Modifier.deaf() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/**
 * Leads to another page. The first picture of a page takes longest, and by the clock the movement would be over before the second
 * one: so no picture counts for more than a thirtieth of a second.
 */
private suspend fun <S> SeekableTransitionState<S>.come(target: S) {
    val speed = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
    // nothing moves on this phone, or the way has begun already, e.g. with the finger
    if (speed == 0f || currentState != targetState || currentState == target) return animateTo(target)
    seekTo(0f, target)
    val all = Motion.COME * 1_000_000f * speed
    var gone = 0L
    var last = withFrameNanos { it }
    while (true) {
        val now = withFrameNanos { it }
        gone += (now - last).coerceAtMost(Motion.PICTURE)
        last = now
        if (gone >= all) break
        seekTo(gone / all, target)
    }
    snapTo(target)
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
    Page.TrashPage -> TrashPage()
}

@Composable
private fun TabBar(nav: Nav) = Column(Modifier.background(look.bar)) {
    val library = library
    val now = now
    val open = remember(library, now) { library.plans.count { (it.overdue(now) || it.open && it.due <= now.toLocalDate()) && library.pet(it.petId)?.present == true } }
    Box(Modifier.fillMaxWidth().height(1.dp).background(look.border))
    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).height(68.dp)) {
        TabButton(Icons.Home, "Home", Page.Home, nav)
        TabButton(Icons.Note, "Diary", Page.Diary, nav)
        TabButton(Icons.Calendar, "Planner", Page.Planner, nav, open)
        TabButton(Icons.Paw, "Pets", Page.Pets, nav)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabButton(icon: ImageVector, text: String, page: Page.Tab, nav: Nav, badge: Int = 0) {
    val current = nav.top.page == page
    Column(
        Modifier.weight(1f).fillMaxHeight().tap(RoundedCornerShape(16.dp), down = look.bar, role = Role.Tab) { nav.choose(page) }.semantics { selected = current }.padding(top = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp, 32.dp).background(if (current) look.accentSoft else look.bar, CircleShape), Alignment.Center) {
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
    AnimatedVisibility(
        toast != null, modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)).padding(start = 12.dp, end = 12.dp, bottom = 80.dp),
        enter = fadeIn(tween(Motion.STATE)) + slideInVertically(tween(Motion.STATE)) { it / 3 }, exit = fadeOut(tween(Motion.GO)),
    ) {
        val shown = last ?: return@AnimatedVisibility
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(8.dp)).background(look.text, RoundedCornerShape(8.dp)).heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, end = 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(shown.text, Modifier.weight(1f).padding(vertical = 12.dp), look.bg, style = Type.tab.copy(fontWeight = FontWeight.Normal))
            if (shown.action != null) Box(
                Modifier.heightIn(min = 44.dp).tap(down = look.bg.copy(alpha = 0.15f), ground = look.bg.copy(alpha = 0f)) { shell.toast = null; shown.onAction() }.padding(horizontal = 12.dp), Alignment.Center,
            ) { Text(shown.action, color = look.toastAction, style = Type.tab.copy(fontWeight = FontWeight.Bold)) }
        }
    }
}

/** A question in the middle of the screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Ask(question: Question, onClose: () -> Unit) {
    var text by remember(question) { mutableStateOf("") }
    BasicAlertDialog(onClose) {
        Column(Modifier.background(look.bg, RoundedCornerShape(24.dp)).padding(24.dp), Arrangement.spacedBy(12.dp)) {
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
