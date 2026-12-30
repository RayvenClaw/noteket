package at.linuxio.noteket.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.high
import at.linuxio.noteket.phone.image
import at.linuxio.noteket.phone.wide
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pictures and PDFs on the whole screen. */
@Composable
fun ViewerPage(names: List<String>, start: Int) {
    val shell = shell
    val library = library
    if (names.isEmpty()) return
    val pager = rememberPagerState(start.coerceIn(names.indices)) { names.size }
    val name = names[pager.currentPage.coerceIn(names.indices)]
    // the same file can belong to several things
    fun of(owner: Owner) = library.attachments.firstOrNull { it.file == name && it.owner == owner }
    // papers of the pet itself can be deleted here; what belongs to anything else is changed there
    val paper = of(Owner.PET)
    var zoomed by remember { mutableStateOf(false) }
    val today = today
    val file = library.attachments.firstOrNull { it.file == name }
    val entry = of(Owner.ENTRY)?.let { library.entry(it.ownerId) }
    val pet = library.pet(entry?.petId ?: paper?.ownerId ?: of(Owner.PLAN)?.let { library.plan(it.ownerId)?.petId })
    var cutting by rememberSaveable { mutableStateOf<String?>(null) }
    CropDialog(cutting, { cutting = null }) { made ->
        cutting = null
        if (pet != null) shell.act("This is ${pet.name}'s picture now") {
            shell.repo.save(pet.copy(photo = made.file))
            suspend { shell.repo.save(pet) }
        }
    }
    // pushed down far enough it closes, as pictures do everywhere
    val pushed = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 120.dp.toPx() }
    Column(
        Modifier.fillMaxSize().draggable(
            rememberDraggableState { by -> scope.launch { pushed.snapTo((pushed.value + by).coerceAtLeast(0f)) } }, Orientation.Vertical, enabled = !zoomed && !name.endsWith(".pdf"),
            onDragStopped = { speed -> if (pushed.value > far || speed > 3000 && pushed.value > far / 4) shell.back() else pushed.animateTo(0f, tween(Motion.GO, easing = Motion.settle)) },
        ),
    ) {
        TopBar(if (names.size > 1) "${pager.currentPage + 1} of ${names.size}" else library.attachments.firstOrNull { it.file == name }?.name.orEmpty(), { shell.back() })
        HorizontalPager(pager, Modifier.weight(1f).offset { IntOffset(0, pushed.value.toInt()) }.graphicsLayer { alpha = 1 - (pushed.value / far / 3).coerceIn(0f, 0.6f) }.background(if (look.dark) look.surface2 else look.bg), userScrollEnabled = !zoomed, pageSpacing = 16.dp) { i ->
            val current = i == pager.currentPage
            val onZoom = { large: Boolean -> if (i == pager.currentPage) zoomed = large }
            if (names[i].endsWith(".pdf")) PdfPages(names[i], current, onZoom) else ZoomPicture(names[i], current, onZoom)
        }
        // what it belongs to, unless one has just come from there
        if (entry != null && (shell.nav.below?.page as? Page.OneEntry)?.id != entry.id && shell.nav.below?.page !is Page.EntryForm) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            NavRow(entry.heading(settings.imperial), parts(pet?.name, entry.date.near(today)), kindIcon(entry.kind)) { shell.go(Page.OneEntry(entry.id)) }
        }
        ToolBar(listOfNotNull(
            if (pet != null && file?.isImage == true) Tool(Icons.Paw, "Pet's picture", "Make it ${pet.name}'s picture") { cutting = name } else null,
            Tool(Icons.Share, "Share") { shell.share(listOf(shell.app.files.file(name))) },
            if (paper != null) Tool(Icons.Trash, "Delete") {
                shell.back()
                shell.act("Deleted") { shell.repo.removeAttachment(paper.id) }
            } else null,
        ))
    }
}

/**
 * How large something is shown, and which part of it. It never leaves the [frame] further than it is larger, so that it cannot
 * get lost. [content] is how much room it takes in the frame at its usual size.
 */
@Stable
class Lens(private val most: Float) {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    val large by derivedStateOf { scale > 1f }
    var frame = Size.Zero
    var content: Size? = null

    private fun held(at: Offset, scale: Float): Offset {
        val inside = content ?: frame
        val x = ((inside.width * scale - frame.width) / 2).coerceAtLeast(0f)
        val y = ((inside.height * scale - frame.height) / 2).coerceAtLeast(0f)
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }

    /** Fingers around [middle], measured from the middle of the frame, make it larger by [zoom] and move it by [pan]. Gives back what there was no room for. */
    fun by(middle: Offset, zoom: Float, pan: Offset): Offset {
        val next = (scale * zoom).coerceIn(1f, most)
        val wanted = (offset - middle) * (next / scale) + middle + pan
        scale = next
        offset = held(wanted, next)
        return wanted - offset
    }

    /** One sees the way there: with what lies at [at] in the middle, or as it was at first. */
    suspend fun turn(at: Offset) {
        val (fromScale, fromOffset) = scale to offset
        val toScale = if (large) 1f else DOUBLE
        val toOffset = held(if (large) Offset.Zero else (Offset(frame.width / 2, frame.height / 2) - at) * DOUBLE, toScale)
        pace(Motion.COME) {
            val way = Motion.rest.transform(it)
            scale = fromScale + (toScale - fromScale) * way
            offset = lerp(fromOffset, toOffset, way)
        }
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private companion object {
        /** What a double tap makes of it. */
        const val DOUBLE = 2.5f
    }
}

/**
 * Two fingers make what is in it larger, a double tap too; one finger moves it only then, and it glides on when it is let go.
 * Otherwise that finger is left to others, who scroll or turn the page. [onRest] gets how far it was pushed beyond its end.
 */
@Composable
private fun Zoomable(zoom: Lens, current: Boolean, onZoom: (Boolean) -> Unit, onRest: (Offset) -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val moves = remember { arrayOfNulls<Job>(1) }
    val rest by rememberUpdatedState(onRest)
    LaunchedEffect(zoom.large, current) { if (current) onZoom(zoom.large) else { moves[0]?.cancel(); zoom.reset() } }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { zoom.frame = it.toSize(); zoom.by(Offset.Zero, 1f, Offset.Zero) }.pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { at -> moves[0]?.cancel(); moves[0] = scope.launch { zoom.turn(at) } })
        }.pointerInput(Unit) {
            awaitEachGesture {
                val speed = VelocityTracker()
                var fingers = 0
                var way = Offset.Zero
                var taken = false
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    // before what scrolls in it, and before the pages it lies on
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.filter { it.pressed }
                    if (down.size != fingers) speed.resetTracking()
                    fingers = down.size
                    val by = event.calculateZoom()
                    val pan = event.calculatePan()
                    way += pan
                    // a finger that taps is never quite still
                    if (fingers > 1) taken = true else if (zoom.large && way.getDistance() > viewConfiguration.touchSlop) taken = true
                    if (!taken || !zoom.large && fingers < 2) continue
                    if (fingers == 1) speed.addPosition(down[0].uptimeMillis, down[0].position)
                    if (by != 1f || pan != Offset.Zero) {
                        // the fingers have it now
                        moves[0]?.cancel()
                        val middle = event.calculateCentroid(false).let { if (it == Offset.Unspecified) Offset.Zero else it - Offset(size.width / 2f, size.height / 2f) }
                        rest(zoom.by(middle, by, pan))
                    }
                    event.changes.forEach { if (it.positionChanged() || !it.pressed) it.consume() }
                } while (event.changes.any { it.pressed })
                val thrown = speed.calculateVelocity()
                if (taken && zoom.large && Offset(thrown.x, thrown.y).getDistance() > THROWN.toPx()) moves[0] = scope.launch {
                    var gone = Offset.Zero
                    AnimationState(Offset.VectorConverter, Offset.Zero, Offset(thrown.x, thrown.y)).animateDecay(exponentialDecay(2f)) {
                        rest(zoom.by(Offset.Zero, 1f, value - gone))
                        gone = value
                    }
                }
            }
        },
        Alignment.Center, content = content,
    )
}

/** So fast a finger is when it throws something, in dp a second. */
private val THROWN = 120.dp

private fun Modifier.zoomed(zoom: Lens) = graphicsLayer { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.offset.x; translationY = zoom.offset.y }

@Composable
private fun ZoomPicture(name: String, current: Boolean, onZoom: (Boolean) -> Unit) {
    val zoom = remember { Lens(6f) }
    var shape by remember(name) { mutableStateOf<Size?>(null) }
    var broken by remember(name) { mutableStateOf(false) }
    if (broken) return Broken()
    Zoomable(zoom, current, onZoom) {
        Photo(
            // without the empty stripes beside it, which are nothing to look at
            name, Files.LONGEST, Modifier.fillMaxSize().onSizeChanged { frame -> zoom.content = shape?.fitted(frame.toSize()) }.zoomed(zoom),
            "Picture", ContentScale.Fit, Color.Transparent,
        ) { read ->
            if (read == null) broken = true else {
                shape = Size(read.wide.toFloat(), read.high.toFloat())
                zoom.content = shape?.fitted(zoom.frame)
            }
        }
    }
}

/** How large it is if all of it shall be seen in the [frame]. */
private fun Size.fitted(frame: Size) = this * minOf(frame.width / width, frame.height / height)

/** Instead of an empty page. */
@Composable
internal fun Broken(text: String = "The file is missing or damaged. It may still be in a backup.") = Empty(Icons.Alert, "This cannot be shown", text)

/** As long as a page of a PDF is drawn, and as long as it is while one looks closer. */
private const val PAGE = 1800
private const val CLOSER = 2800

@Composable
private fun PdfPages(name: String, current: Boolean, onZoom: (Boolean) -> Unit) {
    val file = shell.app.files.file(name)
    val images = shell.app.files.images
    val pages by produceState<Int?>(null, name) { value = withContext(diskThreads) { images.pdfPages(file) } }
    val zoom = remember { Lens(5f) }
    val list = rememberLazyListState()
    val longest by remember { derivedStateOf { if (zoom.scale > 1.3f) CLOSER else PAGE } }
    val count = pages ?: return
    if (count == 0) return Broken("Another app may be able to open it: tap Share.")
    // where the enlarged part ends, the pages go on
    Zoomable(zoom, current, onZoom, { list.dispatchRawDelta(-it.y / zoom.scale) }) {
        LazyColumn(Modifier.fillMaxSize().zoomed(zoom), list, PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(count) { page ->
                // the one that is there stays until the sharper one is ready
                val picture by produceState<Picture?>(null, name, page, longest) {
                    if ((value?.let { maxOf(it.wide, it.high) } ?: 0) < longest - 1) withContext(diskThreads) { runCatching { images.pdfPage(file, page, longest) }.getOrNull() }?.let { value = it }
                }
                val shown = picture
                if (shown == null) Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
                else Image(remember(shown) { shown.image() }, "Page ${page + 1}", Modifier.fillMaxWidth().aspectRatio(shown.wide.toFloat() / shown.high), contentScale = ContentScale.FillWidth)
            }
        }
    }
}

/** Gives files to another app, which the user chooses. */
fun Shell.share(files: List<File>, name: String? = null) = open("There is no app to share with.") { share(files, name) }
