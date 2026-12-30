package at.linuxio.noteket.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.image

/** A picture of ours, or the first page of a PDF. [onRead] is told what is shown, or null if it cannot be read. */
@Composable
fun Photo(
    name: String, longest: Int, modifier: Modifier = Modifier, description: String? = null, scale: ContentScale = ContentScale.Crop, ground: Color = look.surface2,
    onRead: (Picture?) -> Unit = {},
) {
    val files = shell.app.files
    val ready = remember(name, longest) { files.ready(name, longest) }
    // until the large one is there, the small one that is there already
    val small = remember(name, longest) { ready ?: if (longest > Files.THUMB) files.ready(name, Files.THUMB) else null }
    val picture by produceState(small, name, longest) {
        value = small
        value?.let(onRead)
        if (ready == null) files.load(name, longest).let { read ->
            if (read != null) value = read
            if (read != null || small == null) onRead(read)
        }
    }
    // one that was not there yet comes gently
    val seen by animateFloatAsState(if (picture != null) 1f else 0f, Motion.even(Motion.STATE), label = "seen")
    Box(modifier.background(ground)) {
        picture?.let { Image(remember(it) { it.image() }, description, Modifier.fillMaxSize().graphicsLayer { alpha = if (small != null) 1f else seen }, contentScale = scale) }
    }
}

/** The pet's picture, or its species in its own colour: both have the shape of all icons. */
@Composable
fun Avatar(pet: Pet?, size: Dp) {
    if (pet == null) return IconTile(Icons.Paw, size)
    Hued(pet.hue) {
        if (pet.photo != null) Photo(pet.photo, 320, Modifier.size(size).clip(Shapes.tile)) else IconTile(speciesIcon(pet.species), size)
    }
}

/** The pictures and PDFs of a form: they can be looked at, taken away, and more can be added. */
@Composable
fun AttachmentsField(files: List<Attachment>, onChange: (List<Attachment>) -> Unit) {
    val shell = shell
    val current by androidx.compose.runtime.rememberUpdatedState(files)
    val taking = rememberTaking { taken -> onChange(current + taken) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pictures and papers", color = look.muted, style = Type.muted.strong())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            for (file in files) Box {
                Thumb(file, 92.dp) { shell.go(Page.Viewer(files.map { it.file }, files.indexOf(file))) }
                // larger than it looks: beside it a tap opens the picture
                Box(Modifier.align(Alignment.TopEnd).size(48.dp).tap(CircleShape) { onChange(files - file) }.semantics { contentDescription = "Remove picture" }.padding(4.dp), Alignment.TopEnd) {
                    Box(Modifier.size(28.dp).background(look.surface, CircleShape), Alignment.Center) { Pic(Icons.Close, look.text, 18.dp) }
                }
            }
            if (taking.busy) Box(Modifier.size(92.dp).background(look.surface2, Shapes.radius), Alignment.Center) { Muted("…") }
            TakeTile(Icons.Camera, "Camera", taking.camera)
            TakeTile(Icons.Image, "Pictures", taking.pictures)
            TakeTile(Icons.Doc, "PDF", taking.document)
        }
    }
}

@Composable
private fun TakeTile(icon: ImageVector, text: String, onClick: () -> Unit) = Column(
    Modifier.size(92.dp).tap(Shapes.radius, look.surface, onTap = onClick).border(1.dp, look.border, Shapes.radius),
    Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Pic(icon, look.accent)
    Text(text, color = look.text, style = Type.small)
}

/** Pictures that were shared from another app belong to what they were shared for: the form that was chosen takes them. */
@Composable
fun TakeShared(onTaken: (List<Attachment>) -> Unit) {
    val shell = shell
    LaunchedEffect(Unit) {
        if (shell.shared.isEmpty()) return@LaunchedEffect
        onTaken(shell.shared)
        shell.shared = emptyList()
    }
}

/** The first picture of something, in the shape of the icon that otherwise stands there. */
@Composable
fun Cover(owner: Owner, id: Long, size: Dp = 40.dp, otherwise: @Composable () -> Unit) {
    val cover = library.cover(owner, id) ?: return otherwise()
    Photo(cover.file, 320, Modifier.size(size).clip(Shapes.tile))
}

/** All pictures on the page of what they belong to: one large, several side by side. */
@Composable
fun Pictures(files: List<Attachment>) {
    if (files.isEmpty()) return
    val shell = shell
    val names = files.map { it.file }
    if (files.size == 1) Box(Modifier.fillMaxWidth().height(260.dp).tap(Shapes.round, look.surface2) { shell.go(Page.Viewer(names)) }) { Photo(names[0], 1280, Modifier.fillMaxSize(), "Picture") }
    else for (line in files.withIndex().chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((i, file) in line) Box(Modifier.weight(1f).height(170.dp).tap(Shapes.radius, look.surface2) { shell.go(Page.Viewer(names, i)) }) { ThumbContent(file) }
    }
}

/** A small square picture; a PDF says so. */
@Composable
fun Thumb(file: Attachment, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(size).tap(Shapes.radius, look.surface2, onTap = onClick).semantics { contentDescription = if (file.isImage) "Picture" else "PDF ${file.name}" }) { ThumbContent(file) }

@Composable
fun ThumbContent(file: Attachment) = Box(Modifier.fillMaxSize()) {
    Photo(file.file, 320, Modifier.fillMaxSize())
    if (!file.isImage) Text(
        file.name.ifEmpty { "PDF" }, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(look.surface.copy(alpha = 0.92f)).padding(horizontal = 6.dp, vertical = 3.dp),
        look.text, style = Type.tag, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
