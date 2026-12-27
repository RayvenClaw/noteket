package at.linuxio.noteket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.logic.Choice
import at.linuxio.noteket.logic.Month
import at.linuxio.noteket.logic.full
import at.linuxio.noteket.logic.minusMonths
import at.linuxio.noteket.logic.month
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.plusMonths
import at.linuxio.noteket.logic.short
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.phone.firstDayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number

// Days and times: the fields, and what opens to choose them.

@Composable
fun DayField(
    label: String, value: LocalDate?, modifier: Modifier = Modifier, placeholder: String = label, clearable: Boolean = false,
    from: LocalDate? = null, to: LocalDate? = null, ground: Color = look.bg, onChange: (LocalDate?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PickField(label, value?.let { day -> day.near(today).let { if (it.length > 9) day.text() else it } }, Icons.Calendar, modifier, placeholder, ground, if (clearable) ({ onChange(null) }) else null) { open = true }
    DayDialog(open, value ?: today, from, to, { open = false }) { open = false; onChange(it) }
}

@Composable
fun TimeField(label: String, value: LocalTime?, modifier: Modifier = Modifier, placeholder: String = label, clearable: Boolean = true, ground: Color = look.bg, onChange: (LocalTime?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickField(label, value?.text(), Icons.Clock, modifier, placeholder, ground, if (clearable) ({ onChange(null) }) else null) { open = true }
    TimeDialog(open, value ?: LocalTime.of(now.hour, 0), { open = false }) { open = false; onChange(it) }
}

/** The box both have: what does not fit can be scrolled, and the two buttons are always there. */
@Composable
private fun Chooser(onClose: () -> Unit, onDone: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.padding(horizontal = 4.dp).widthIn(max = 352.dp).fillMaxWidth().background(look.bg, RoundedCornerShape(24.dp)).padding(8.dp),
) {
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), content = content)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
        TextButton("Cancel", onClick = onClose)
        TextButton("OK", onClick = onDone)
    }
}

/** Something to choose from among others: round, and in the accent colour if it is chosen. [ring] marks what is now. */
@Composable
private fun Pickable(text: String, name: String, chosen: Boolean, modifier: Modifier = Modifier, ring: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.height(Sizes.control).alpha(if (enabled) 1f else 0.4f).tap(CircleShape, enabled = enabled, onTap = onClick).semantics { contentDescription = name; selected = chosen }.padding(4.dp)
        .then(if (chosen) Modifier.background(look.accent, CircleShape) else if (ring) Modifier.border(1.5.dp, look.accent, CircleShape) else Modifier),
    Alignment.Center,
) {
    Text(
        text, Modifier.clearAndSetSemantics { }, if (chosen) look.onAccent else look.text,
        style = Type.tab.copy(fontWeight = if (chosen || ring) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1,
    )
}

// ---- days ----

private enum class Zoom { DAYS, MONTHS, YEARS }

private val DAYS_HIGH = 312.dp
/** So many weeks have room for every month: the box stays as high as it is. */
private const val WEEKS = 6

/** A month to choose a day in. Its name leads to the years, and a year to its months: a day long ago is four taps away. */
@Composable
fun DayDialog(open: Boolean, value: LocalDate, from: LocalDate?, to: LocalDate?, onClose: () -> Unit, onPick: (LocalDate) -> Unit) = Over(Unit.takeIf { open }, "Choose a day", onClose) {
    val today = today
    val choice = remember(from, to, today) { Choice(from, to, today) }
    var chosen by remember { mutableStateOf(choice.nearest(value)) }
    var shown by remember { mutableStateOf(chosen) }
    var zoom by remember { mutableStateOf(Zoom.DAYS) }
    val month = remember(shown) { Month(shown, firstDayOfWeek()) }
    val before = month.first.minusMonths(1)
    val after = month.first.plusMonths(1)
    Chooser(onClose, { onPick(chosen) }) {
        Text("${chosen.dayOfWeek.short} ${chosen.text()}", Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp), look.accentText, style = Type.main)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.height(Sizes.control).tap(CircleShape) { zoom = if (zoom == Zoom.DAYS) Zoom.YEARS else Zoom.DAYS }
                    .semantics(mergeDescendants = true) { contentDescription = if (zoom == Zoom.DAYS) "${month.first.month()}, choose a year" else "Back to the days" }.padding(horizontal = 12.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                val title = when (zoom) { Zoom.DAYS -> month.first.month(); Zoom.MONTHS -> "${shown.year}"; Zoom.YEARS -> "Choose a year" }
                Text(title, Modifier.clearAndSetSemantics { }, look.text, style = Type.heading, maxLines = 1)
                Pic(Icons.Down, look.muted, 18.dp, Modifier.rotate(if (zoom == Zoom.DAYS) 0f else 180f))
            }
            Spacer(Modifier.weight(1f))
            if (zoom == Zoom.DAYS) {
                IconButton(Icons.Back, "Previous month", tint = look.muted, enabled = choice.month(before)) { shown = before }
                IconButton(Icons.Next, "Next month", tint = look.muted, enabled = choice.month(after)) { shown = after }
            }
        }
        // the months lie side by side, and what is wider lies below
        val turner = rememberTurn(zoom to month.first, if (zoom == Zoom.DAYS) month.first.year * 12 + month.first.month.number else 0)
        var pushed by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 40.dp.toPx() }
        val ahead = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
        Box(
            Modifier.fillMaxWidth().heightIn(min = DAYS_HIGH).turns(turner).draggable(
                rememberDraggableState { pushed += it }, Orientation.Horizontal, enabled = zoom == Zoom.DAYS, onDragStarted = { pushed = 0f },
                onDragStopped = {
                    if (pushed * ahead > far && choice.month(after)) shown = after
                    if (pushed * ahead < -far && choice.month(before)) shown = before
                },
            ),
        ) {
            when (zoom) {
                Zoom.DAYS -> Weeks(month, WEEKS) { day ->
                    if (day !in month) Spacer(Modifier.weight(1f).height(Sizes.control))
                    else Pickable("${day.day}", "${day.dayOfWeek.full}, ${day.text()}", day == chosen, Modifier.weight(1f), day == today, day in choice) { chosen = day }
                }
                Zoom.MONTHS -> Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(16.dp)) {
                    for (row in 0 until 4) Row {
                        for (n in row * 3 + 1..row * 3 + 3) {
                            val first = LocalDate.of(shown.year, n, 1)
                            Pickable(first.month.short, first.month(), shown.month == first.month, Modifier.weight(1f), first == today.let { LocalDate.of(it.year, it.month.number, 1) }, choice.month(first)) {
                                shown = first
                                zoom = Zoom.DAYS
                            }
                        }
                    }
                }
                Zoom.YEARS -> {
                    val years = choice.years
                    LazyVerticalGrid(
                        GridCells.Fixed(4), Modifier.fillMaxWidth().height(DAYS_HIGH),
                        rememberLazyGridState((shown.year - years.first - 8).coerceAtLeast(0)),
                    ) {
                        items(years.count(), { years.first + it }) { i ->
                            val year = years.first + i
                            Pickable("$year", "$year", year == shown.year, ring = year == today.year) {
                                shown = LocalDate.of(year, shown.month.number, 1)
                                zoom = Zoom.MONTHS
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- times ----

/** The hours of a day, and then the minutes in steps of five; the ones between are a tap or a few away. */
@Composable
fun TimeDialog(open: Boolean, value: LocalTime, onClose: () -> Unit, onPick: (LocalTime) -> Unit) = Over(Unit.takeIf { open }, "Choose a time", onClose) {
    var hour by remember { mutableStateOf(value.hour) }
    var minute by remember { mutableStateOf(value.minute) }
    var minutes by remember { mutableStateOf(false) }
    Chooser(onClose, { onPick(LocalTime.of(hour, minute)) }) {
        Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Part("Hour", hour, !minutes) { minutes = false }
            Text(":", Modifier.clearAndSetSemantics { }, look.text, style = Type.time)
            Part("Minute", minute, minutes) { minutes = true }
        }
        Column(Modifier.fillMaxWidth().heightIn(min = 192.dp).turns(rememberTurn(minutes, if (minutes) 1 else 0))) {
            if (!minutes) for (row in 0 until 4) Row {
                for (n in row * 6 until row * 6 + 6) Pickable(two(n), "$n o'clock", n == hour, Modifier.weight(1f)) { hour = n; minutes = true }
            } else {
                for (row in 0 until 2) Row {
                    for (n in row * 6 until row * 6 + 6) Pickable(two(n * 5), "${n * 5} minutes", n * 5 == minute, Modifier.weight(1f)) { minute = n * 5 }
                }
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    Button("− 1", Modifier.semantics { contentDescription = "One minute less" }) { minute = (minute + 59) % 60 }
                    Button("+ 1", Modifier.semantics { contentDescription = "One minute more" }) { minute = (minute + 1) % 60 }
                }
            }
        }
    }
}

private fun two(n: Int) = "$n".padStart(2, '0')

/** The hour or the minute that is chosen; a tap leads to all of them. */
@Composable
private fun Part(name: String, value: Int, chosen: Boolean, onClick: () -> Unit) = Box(
    Modifier.widthIn(min = 88.dp).heightIn(min = 64.dp).tap(RoundedCornerShape(12.dp), eased(if (chosen) look.accentSoft else look.surface2), role = Role.Tab, onTap = onClick)
        .semantics { contentDescription = "$name ${two(value)}"; selected = chosen }.padding(horizontal = 12.dp),
    Alignment.Center,
) { Text(two(value), Modifier.clearAndSetSemantics { }, if (chosen) look.accentText else look.text, style = Type.time) }
