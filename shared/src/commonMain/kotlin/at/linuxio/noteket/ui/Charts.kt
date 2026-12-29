package at.linuxio.noteket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.logic.daysBetween
import at.linuxio.noteket.logic.inYear
import at.linuxio.noteket.logic.inYears
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.scale
import at.linuxio.noteket.logic.text
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Without a [time] it lies where its day begins. */
data class Point(val day: LocalDate, val value: Double, val time: LocalTime? = null)

/**
 * How one thing went over time. One series, so its name is the title above it. A finger on it reads single values; all
 * of them stand in the list below the chart.
 */
@Composable
fun LineChart(points: List<Point>, text: (Double) -> String, modifier: Modifier = Modifier, height: Dp = 200.dp, band: ClosedFloatingPointRange<Double>? = null, bare: Boolean = false) {
    if (points.isEmpty()) return
    val look = look
    val measurer = rememberTextMeasurer()
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val first = points.first().day
    val last = points.last().day
    // where each of them lies between the first and the last one, from 0 to 1; without times those of one day lie side by side
    val shares = remember(points) {
        fun at(point: Point) = daysBetween(first, point.day) + (point.time?.toSecondOfDay() ?: 0) / 86_400f
        val start = at(points.first())
        val span = at(points.last()) - start
        points.mapIndexed { i, point -> if (span > 0) (at(point) - start) / span else i / points.lastIndex.coerceAtLeast(1).toFloat() }
    }
    val low = minOf(remember(points) { points.minOf { it.value } }, band?.start ?: Double.MAX_VALUE)
    val high = maxOf(remember(points) { points.maxOf { it.value } }, band?.endInclusive ?: -Double.MAX_VALUE)
    val scale = remember(low, high) { scale(low, high, if (bare) 2 else 4) }
    val style = Type.tag.copy(color = look.muted)
    val labels = remember(scale, style) { if (bare) emptyList() else scale.ticks.map { it to measurer.measure(text(it), style, maxLines = 1) } }
    val describe = "From ${text(points.first().value)} on ${first.inYear()} to ${text(points.last().value)} on ${points.last().day.inYear()}"
    Column(modifier) {
        if (!bare) {
            val shown = points[picked ?: points.lastIndex]
            Text(text(shown.value), color = look.text, style = Type.figure)
            Muted(parts(shown.day.text(), shown.time?.text()), Modifier.padding(bottom = 10.dp))
        }
        val touch = if (bare) Modifier else Modifier.pointerInput(points) {
            fun pick(x: Float) {
                val left = labels.maxOfOrNull { it.second.size.width }?.plus(10.dp.toPx()) ?: 0f
                val share = ((x - left) / (size.width - left - 8.dp.toPx())).coerceIn(0f, 1f)
                picked = points.indices.minBy { abs(shares[it] - share) }
            }
            detectTapGestures { pick(it.x) }
        }.pointerInput(points) {
            detectHorizontalDragGestures { change, _ ->
                val left = labels.maxOfOrNull { it.second.size.width }?.plus(10.dp.toPx()) ?: 0f
                val share = ((change.position.x - left) / (size.width - left - 8.dp.toPx())).coerceIn(0f, 1f)
                picked = points.indices.minBy { abs(shares[it] - share) }
                change.consume()
            }
        }
        Canvas(Modifier.fillMaxWidth().height(height).then(touch).semantics { contentDescription = describe }) {
            val left = if (bare) 5.dp.toPx() else (labels.maxOfOrNull { it.second.size.width } ?: 0) + 10.dp.toPx()
            val right = size.width - if (bare) 5.dp.toPx() else 8.dp.toPx()
            val top = 10.dp.toPx()
            val bottom = size.height - if (bare) 6.dp.toPx() else 26.dp.toPx()
            fun y(value: Double) = (bottom - (value - scale.from) / (scale.to - scale.from) * (bottom - top)).toFloat()
            fun x(i: Int) = if (points.size == 1) (left + right) / 2 else left + shares[i] * (right - left)

            if (band != null) {
                val a = y(band.endInclusive.coerceAtMost(scale.to))
                val b = y(band.start.coerceAtLeast(scale.from))
                drawRect(look.accentSoft.copy(alpha = 0.55f), Offset(left, a), Size(right - left, b - a))
            }
            for ((value, label) in labels) {
                drawLine(look.border, Offset(left, y(value)), Offset(right, y(value)), 1.dp.toPx())
                drawText(label, topLeft = Offset(left - 8.dp.toPx() - label.size.width, y(value) - label.size.height / 2f))
            }
            if (!bare) {
                // of a single day the hours say more
                val hours = first == last && points.size > 1
                val years = daysBetween(first, last) > 300
                fun name(point: Point) = (if (hours) point.time?.text() else null) ?: if (years) point.day.inYears() else point.day.inYear()
                val a = measurer.measure(name(points.first()), style)
                val b = measurer.measure(name(points.last()), style)
                if (points.size > 1) {
                    drawText(a, topLeft = Offset(left, size.height - a.size.height))
                    drawText(b, topLeft = Offset(right - b.size.width, size.height - b.size.height))
                } else drawText(a, topLeft = Offset((left + right - a.size.width) / 2, size.height - a.size.height))
            }
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.value)) else path.lineTo(x(i), y(p.value)) }
            drawPath(path, look.accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // with many of them the points would only hide the line
            val dots = if (points.size <= 30 && !bare) points.indices.toList() else listOf(points.lastIndex)
            for (i in dots) {
                val at = Offset(x(i), y(points[i].value))
                drawCircle(look.surface, 5.5.dp.toPx(), at)
                drawCircle(look.accent, 3.5.dp.toPx(), at)
            }
            picked?.let { i ->
                val at = Offset(x(i), y(points[i].value))
                drawLine(look.borderControl, Offset(at.x, top), Offset(at.x, bottom), 1.dp.toPx())
                drawCircle(look.surface, 8.dp.toPx(), at)
                drawCircle(look.accent, 6.dp.toPx(), at)
            }
        }
    }
}

/** Sums side by side, e.g. what each month has cost. A tap reads one of them. */
@Composable
fun BarChart(bars: List<Pair<String, Double>>, text: (Double) -> String, modifier: Modifier = Modifier, height: Dp = 180.dp, picked: Int?, onPick: (Int?) -> Unit) {
    val look = look
    val measurer = rememberTextMeasurer()
    val style = Type.tag.copy(color = look.muted)
    val scale = remember(bars) { scale(0.0, bars.maxOfOrNull { it.second } ?: 0.0, 3, zero = true) }
    val labels = remember(scale, style) { scale.ticks.map { it to measurer.measure(text(it), style, maxLines = 1) } }
    val describe = bars.filter { it.second > 0 }.joinToString { "${it.first}: ${text(it.second)}" }
    Canvas(
        modifier.fillMaxWidth().height(height).pointerInput(bars, picked) {
            detectTapGestures {
                val left = labels.maxOf { it.second.size.width } + 10.dp.toPx()
                val i = ((it.x - left) / ((size.width - left) / bars.size)).toInt()
                onPick(if (it.x < left || i !in bars.indices || i == picked) null else i)
            }
        }.semantics { contentDescription = describe },
    ) {
        val left = labels.maxOf { it.second.size.width } + 10.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun y(value: Double) = (bottom - (value - scale.from) / (scale.to - scale.from) * (bottom - top)).toFloat()
        for ((value, label) in labels) {
            drawLine(look.border, Offset(left, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
            drawText(label, topLeft = Offset(left - 8.dp.toPx() - label.size.width, y(value) - label.size.height / 2f))
        }
        val step = (size.width - left) / bars.size
        val wide = (step * 0.6f).coerceAtMost(24.dp.toPx())
        bars.forEachIndexed { i, (name, value) ->
            val x = left + step * i + (step - wide) / 2
            if (value > 0) {
                val r = CornerRadius(4.dp.toPx().coerceAtMost(wide / 2))
                val bar = Path().apply { addRoundRect(RoundRect(x, y(value).coerceAtMost(bottom - 2.dp.toPx()), x + wide, bottom, topLeftCornerRadius = r, topRightCornerRadius = r)) }
                drawPath(bar, look.accent.copy(alpha = if (picked == null || picked == i) 1f else 0.35f))
            }
            val label = measurer.measure(name.take(1), style)
            drawText(label, if (i == picked) look.text else look.muted, Offset(left + step * i + (step - label.size.width) / 2, size.height - label.size.height))
        }
    }
}
