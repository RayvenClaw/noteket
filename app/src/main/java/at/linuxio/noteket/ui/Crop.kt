package at.linuxio.noteket.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import at.linuxio.noteket.data.Attachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which part of a picture lies in the circle. All of it is measured in the picture's own dots: [size] is how wide the circle is
 * there. The circle never leaves the picture.
 */
data class Cut(val x: Float, val y: Float, val size: Float) {
    fun moved(dx: Float, dy: Float, zoom: Float, width: Int, height: Int): Cut {
        val most = minOf(width, height).toFloat()
        val new = (size / zoom).coerceIn((most / 8).coerceAtLeast(1f), most)
        // what lies in the middle of the circle stays there while it gets smaller or larger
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

/** Moves and enlarges a picture under a circle, for a pet's page. */
@Composable
fun CropDialog(name: String, onClose: () -> Unit, onDone: (Attachment) -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val shell = shell
    val picture by produceState<Bitmap?>(null, name) { value = shell.app.files.load(name, 1600) }
    var cut by remember(name) { mutableStateOf<Cut?>(null) }
    var busy by remember { mutableStateOf(false) }
    val look = look
    // it has a window of its own, which knows only whether the phone is dark
    val view = LocalView.current
    LaunchedEffect(view, look.dark) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !look.dark
            isAppearanceLightNavigationBars = !look.dark
        }
    }
    Column(Modifier.fillMaxSize().background(look.bg).safeDrawingPadding()) {
        TopBar("Move and enlarge", onClose)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(look.surface)) {
            val wide = constraints.maxWidth.toFloat()
            val high = constraints.maxHeight.toFloat()
            val shown = picture ?: return@BoxWithConstraints
            val now = cut ?: Cut.of(shown.width, shown.height)
            val circle = minOf(wide, high) * 0.86f
            var per by remember { mutableFloatStateOf(1f) }
            per = now.size / circle
            val image = remember(shown) { shown.asImageBitmap() }
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = "Picture; move it with one finger, enlarge it with two" }.pointerInput(shown) {
                    detectTransformGestures { _, pan, zoom, _ -> cut = (cut ?: Cut.of(shown.width, shown.height)).moved(pan.x * per, pan.y * per, zoom, shown.width, shown.height) }
                },
            ) {
                val left = (wide - circle) / 2
                val top = (high - circle) / 2
                val scale = circle / now.size
                drawImage(
                    image, dstOffset = IntOffset((left - now.x * scale).toInt(), (top - now.y * scale).toInt()),
                    dstSize = IntSize((shown.width * scale).toInt(), (shown.height * scale).toInt()),
                )
                val hole = Path().apply { addOval(Rect(Offset(left, top), androidx.compose.ui.geometry.Size(circle, circle))) }
                clipPath(hole, ClipOp.Difference) { drawRect(look.bg.copy(alpha = 0.72f)) }
                drawPath(hole, look.accent, style = Stroke(2.dp.toPx()))
            }
        }
        BottomAction {
            Button("Cancel", Modifier.weight(1f), onClick = onClose)
            Button("Use it", Modifier.weight(1f), Icons.Check, primary = true, enabled = picture != null && !busy) {
                val from = picture ?: return@Button
                val part = cut ?: Cut.of(from.width, from.height)
                busy = true
                shell.run { try { onDone(withContext(Dispatchers.IO) { shell.app.files.keep(from.cut(part)) }) } finally { busy = false } }
            }
        }
    }
}

/** What lies in the circle, as a square picture. */
fun Bitmap.cut(part: Cut): Bitmap {
    val size = part.size.toInt().coerceIn(1, minOf(width, height))
    return Bitmap.createBitmap(this, part.x.toInt().coerceIn(0, width - size), part.y.toInt().coerceIn(0, height - size), size, size)
}
