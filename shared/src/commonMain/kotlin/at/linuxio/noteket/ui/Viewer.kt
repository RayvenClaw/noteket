package at.linuxio.noteket.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
    // papers of the pet itself can be deleted here; what belongs to an entry is changed there
    val paper = library.attachments.firstOrNull { it.file == name && it.owner == Owner.PET }
    var zoomed by remember { mutableStateOf(false) }
    val today = today
    val file = library.attachments.firstOrNull { it.file == name }
    val entry = library.attachments.firstOrNull { it.file == name && it.owner == Owner.ENTRY }?.let { library.entry(it.ownerId) }
    val pet = library.pet(entry?.petId ?: paper?.ownerId)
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
            if (names[i].endsWith(".pdf")) PdfPages(names[i]) else ZoomPicture(names[i], i == pager.currentPage) { if (i == pager.currentPage) zoomed = it }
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

/** Two fingers make it larger, a double tap too; one finger moves it only then, and turns the page otherwise. */
@Composable
private fun ZoomPicture(name: String, current: Boolean, onZoom: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    var glide by remember { mutableStateOf<Job?>(null) }
    /** One sees the way there. */
    fun glideTo(large: Float, place: Offset) {
        val (fromScale, fromOffset) = scale to offset
        glide?.cancel()
        glide = scope.launch {
            pace(Motion.COME) {
                val way = Motion.rest.transform(it)
                scale = fromScale + (large - fromScale) * way
                offset = lerp(fromOffset, place, way)
            }
        }
    }
    LaunchedEffect(scale > 1f, current) { if (current) onZoom(scale > 1f) else { glide?.cancel(); scale = 1f; offset = Offset.Zero } }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { at ->
                if (scale > 1f) glideTo(1f, Offset.Zero) else glideTo(2.5f, (Offset(size.width / 2f, size.height / 2f) - at) * 1.5f)
            })
        }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    if ((event.changes.size > 1 || scale > 1f) && (zoom != 1f || pan != Offset.Zero)) {
                        // the fingers have it now
                        glide?.cancel()
                        val next = (scale * zoom).coerceIn(1f, 6f)
                        val middle = event.calculateCentroid(false).let { if (it == Offset.Unspecified) Offset.Zero else it - Offset(size.width / 2f, size.height / 2f) }
                        val moved = (offset - middle) * (next / scale) + middle + pan
                        val room = Offset(size.width * (next - 1) / 2, size.height * (next - 1) / 2)
                        scale = next
                        offset = Offset(moved.x.coerceIn(-room.x, room.x), moved.y.coerceIn(-room.y, room.y))
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
        Alignment.Center,
    ) {
        Photo(
            name, Files.LONGEST, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            "Picture", ContentScale.Fit, Color.Transparent,
        )
    }
}

@Composable
private fun PdfPages(name: String) {
    val file = shell.app.files.file(name)
    val images = shell.app.files.images
    val pages by produceState(0, name) { value = withContext(diskThreads) { images.pdfPages(file) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pages) { page ->
            val picture by produceState<Picture?>(null, name, page) { value = withContext(diskThreads) { runCatching { images.pdfPage(file, page, 1800) }.getOrNull() } }
            val shown = picture
            if (shown == null) Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
            else Image(shown.image(), "Page ${page + 1}", Modifier.fillMaxWidth().aspectRatio(shown.wide.toFloat() / shown.high), contentScale = ContentScale.FillWidth)
        }
    }
}

/** Gives files to another app, which the user chooses. */
fun Shell.share(files: List<File>, name: String? = null) = open("There is no app to share with.") { share(files, name) }
