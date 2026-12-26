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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.phone.image
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// ---- days and times ----

@Composable
fun DayField(
    label: String, value: LocalDate?, modifier: Modifier = Modifier, placeholder: String = label, clearable: Boolean = false,
    from: LocalDate? = null, to: LocalDate? = null, ground: Color = look.bg, onChange: (LocalDate?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PickField(label, value?.let { day -> day.near(today).let { if (it.length > 9) day.text() else it } }, Icons.Calendar, modifier, placeholder, ground, if (clearable) ({ onChange(null) }) else null) { open = true }
    DayDialog(open, value ?: today, from, to, { open = false }) { open = false; onChange(it) }
}

// Material counts in milliseconds of Greenwich
private const val DAY_MILLIS = 86_400_000L
private fun LocalDate.millis() = toEpochDays().toLong() * DAY_MILLIS
private fun dayOf(millis: Long) = LocalDate.fromEpochDays(millis.floorDiv(DAY_MILLIS))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDialog(open: Boolean, value: LocalDate, from: LocalDate?, to: LocalDate?, onClose: () -> Unit, onPick: (LocalDate) -> Unit) = Over(Unit.takeIf { open }, "Choose a day", onClose) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = value.millis(), yearRange = 1970..today.year + 30,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = dayOf(utcTimeMillis)
                return (from == null || day >= from) && (to == null || day <= to)
            }
            override fun isSelectableYear(year: Int) = (from == null || year >= from.year) && (to == null || year <= to.year)
        },
    )
    val colors = DatePickerDefaults.colors(containerColor = look.bg)
    Column(Modifier.requiredWidth(360.dp).heightIn(max = 568.dp).clip(RoundedCornerShape(24.dp)).background(look.bg)) {
        Box(Modifier.weight(1f, false)) { DatePicker(state, colors = colors) }
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton("Cancel", onClick = onClose)
            TextButton("OK") { state.selectedDateMillis?.let { onPick(dayOf(it)) } ?: onClose() }
        }
    }
}

@Composable
fun TimeField(label: String, value: LocalTime?, modifier: Modifier = Modifier, placeholder: String = label, clearable: Boolean = true, ground: Color = look.bg, onChange: (LocalTime?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickField(label, value?.text(), Icons.Clock, modifier, placeholder, ground, if (clearable) ({ onChange(null) }) else null) { open = true }
    TimeDialog(open, value ?: LocalTime.of(now.hour, 0), { open = false }) { open = false; onChange(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(open: Boolean, value: LocalTime, onClose: () -> Unit, onPick: (LocalTime) -> Unit) = Over(Unit.takeIf { open }, "Choose a time", onClose) {
    val state = rememberTimePickerState(value.hour, value.minute, true)
    Column(
        Modifier.padding(horizontal = 20.dp).widthIn(280.dp, 560.dp).background(look.bg, RoundedCornerShape(24.dp)).verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TimePicker(state)
        Row(Modifier.align(Alignment.End)) {
            TextButton("Cancel", onClick = onClose)
            TextButton("OK") { onPick(LocalTime.of(state.hour, state.minute)) }
        }
    }
}

// ---- pictures ----

/** A picture of ours, or the first page of a PDF. */
@Composable
fun Photo(name: String, longest: Int, modifier: Modifier = Modifier, description: String? = null, scale: ContentScale = ContentScale.Crop, ground: Color = look.surface2) {
    val files = shell.app.files
    val ready = remember(name, longest) { files.ready(name, longest) }
    // until the large one is there, the small one that is there already
    val small = remember(name, longest) { ready ?: if (longest > Files.THUMB) files.ready(name, Files.THUMB) else null }
    val picture by produceState(small, name, longest) {
        value = small
        if (ready == null) files.load(name, longest)?.let { value = it }
    }
    // one that was not there yet comes gently
    val seen by animateFloatAsState(if (picture != null) 1f else 0f, Motion.even(Motion.STATE), label = "seen")
    Box(modifier.background(ground)) {
        picture?.let { Image(remember(it) { it.image() }, description, Modifier.fillMaxSize().graphicsLayer { alpha = if (small != null) 1f else seen }, contentScale = scale) }
    }
}

/** The pet's picture in a circle, or its species in its own colour. */
@Composable
fun Avatar(pet: Pet?, size: Dp) {
    if (pet == null) return Badge(Icons.Paw, size)
    Hued(pet.hue) {
        if (pet.photo != null) Photo(pet.photo, 320, Modifier.size(size).clip(CircleShape)) else Badge(speciesIcon(pet.species), size)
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
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).tap(CircleShape, look.bg) { onChange(files - file) }.semantics { contentDescription = "Remove picture" },
                    Alignment.Center,
                ) { Pic(Icons.Close, look.text, 16.dp) }
            }
            if (taking.busy) Box(Modifier.size(92.dp).background(look.surface2, RoundedCornerShape(12.dp)), Alignment.Center) { Muted("…") }
            TakeTile(Icons.Camera, "Camera", taking.camera)
            TakeTile(Icons.Image, "Pictures", taking.pictures)
            TakeTile(Icons.Doc, "PDF", taking.document)
        }
    }
}

@Composable
private fun TakeTile(icon: ImageVector, text: String, onClick: () -> Unit) = Column(
    Modifier.size(92.dp).tap(RoundedCornerShape(12.dp), onTap = onClick).border(1.dp, look.borderControl, RoundedCornerShape(12.dp)),
    Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Pic(icon, look.accent)
    Text(text, color = look.text, style = Type.small)
}

/** A small square picture; a PDF says so. */
@Composable
fun Thumb(file: Attachment, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(size).tap(RoundedCornerShape(12.dp), look.surface2, onTap = onClick).semantics { contentDescription = if (file.isImage) "Picture" else "PDF ${file.name}" }) { ThumbContent(file) }

@Composable
fun ThumbContent(file: Attachment) = Box(Modifier.fillMaxSize()) {
    Photo(file.file, 320, Modifier.fillMaxSize())
    if (!file.isImage) Text(
        file.name.ifEmpty { "PDF" }, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(look.surface.copy(alpha = 0.92f)).padding(horizontal = 6.dp, vertical = 3.dp),
        look.text, style = Type.tag, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
