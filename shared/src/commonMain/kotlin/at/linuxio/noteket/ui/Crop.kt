package at.linuxio.noteket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.high
import at.linuxio.noteket.phone.image
import at.linuxio.noteket.phone.part
import at.linuxio.noteket.phone.wide
import kotlinx.coroutines.withContext

/**
 * Which part of a picture lies in the frame. All of it is measured in the picture's own dots: [size] is how wide the frame is
 * there. The frame never leaves the picture.
 */
data class Cut(val x: Float, val y: Float, val size: Float) {
    fun moved(dx: Float, dy: Float, zoom: Float, width: Int, height: Int): Cut {
        val most = minOf(width, height).toFloat()
        val new = (size / zoom).coerceIn((most / 8).coerceAtLeast(1f), most)
        // what lies in the middle of the frame stays there while it gets smaller or larger
        val x = (x + (size - new) / 2 - dx).coerceIn(0f, width - new)
        val y = (y + (size - new) / 2 - dy).coerceIn(0f, height - new)
        return Cut(x, y, new)
    }

    companion object {
        /** The middle; of an upright picture a little higher, because that is where the head is. */
        fun of(width: Int, height: Int): Cut {
            val size = minOf(width, height).toFloat()
            return Cut((width - size) / 2, (height - size) * 0.35f, size)
        }
    }
}

/** Moves and enlarges a picture under a frame, for a pet's page. */
@Composable
fun CropDialog(name: String?, onClose: () -> Unit, onDone: (Attachment) -> Unit) = Layer(name, onClose) { shown, way ->
    val shell = shell
    val asked by rememberUpdatedState(name)
    var broken by remember(shown) { mutableStateOf(false) }
    val picture by produceState<Picture?>(null, shown) {
        value = shell.app.files.load(shown, 1600)
        broken = value == null
    }
    var cut by remember(shown) { mutableStateOf<Cut?>(null) }
    var busy by remember { mutableStateOf(false) }
    val look = look
    Column(Modifier.fillMaxSize().graphicsLayer { translationY = size.height * (1 - way.at) }.background(look.bg).safeDrawingPadding()) {
        TopBar("Move and enlarge", onClose)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(look.surface)) {
            val wide = constraints.maxWidth.toFloat()
            val high = constraints.maxHeight.toFloat()
            val shown = picture ?: return@BoxWithConstraints if (broken) Broken() else Unit
            val now = cut ?: Cut.of(shown.wide, shown.high)
            val frame = minOf(wide, high) * 0.86f
            var per by remember { mutableFloatStateOf(1f) }
            per = now.size / frame
            val image = remember(shown) { shown.image() }
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = "Picture; move it with one finger, enlarge it with two" }.pointerInput(shown) {
                    detectTransformGestures { _, pan, zoom, _ -> cut = (cut ?: Cut.of(shown.wide, shown.high)).moved(pan.x * per, pan.y * per, zoom, shown.wide, shown.high) }
                },
            ) {
                val left = (wide - frame) / 2
                val top = (high - frame) / 2
                val scale = frame / now.size
                drawImage(
                    image, dstOffset = IntOffset((left - now.x * scale).toInt(), (top - now.y * scale).toInt()),
                    dstSize = IntSize((shown.wide * scale).toInt(), (shown.high * scale).toInt()),
                )
                val hole = Path().apply { addRoundRect(RoundRect(Rect(Offset(left, top), Size(frame, frame)), CornerRadius(frame * 0.3f))) }
                clipPath(hole, ClipOp.Difference) { drawRect(look.bg.copy(alpha = 0.72f)) }
                drawPath(hole, look.accent, style = Stroke(2.dp.toPx()))
            }
        }
        BottomAction {
            Button("Cancel", Modifier.weight(1f), onClick = onClose)
            Button("Use it", Modifier.weight(1f), Icons.Check, primary = true, enabled = picture != null && !busy) {
                val from = picture ?: return@Button
                val part = cut ?: Cut.of(from.wide, from.high)
                busy = true
                shell.run {
                    try {
                        val made = withContext(diskThreads) { shell.app.files.keep(from.cut(part)) }
                        // "Cancel" counts also while it is written
                        if (asked == shown) onDone(made)
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
}

/** What lies in the frame, as a square picture. */
fun Picture.cut(part: Cut): Picture {
    val size = part.size.toInt().coerceIn(1, minOf(wide, high))
    return part(part.x.toInt().coerceIn(0, wide - size), part.y.toInt().coerceIn(0, high - size), size, size)
}
