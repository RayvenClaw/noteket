package at.linuxio.noteket.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.report.Part
import at.linuxio.noteket.report.forSitter
import at.linuxio.noteket.report.forVet
import at.linuxio.noteket.report.reportEntries
import at.linuxio.noteket.report.writeReport
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Chooses what goes into a PDF, and gives it away. */
@Composable
fun ReportPage(petId: Long) {
    val shell = shell
    val library = library
    val settings = settings
    val today = today
    val pets = library.pets
    if (pets.isEmpty()) return
    var id by rememberSaveable { mutableStateOf(pets.firstOrNull { it.id == petId }?.id ?: (pets.firstOrNull { it.present } ?: pets.first()).id) }
    var chosen by rememberDraft { forVet.toList() }
    var range by rememberSaveable { mutableStateOf(1) }
    var busy by remember { mutableStateOf(false) }
    val pet = library.pet(id) ?: return
    val from = listOf(today.minusMonths(3), today.minusYears(1), null)[range]

    suspend fun make(): File {
        val photo = pet.photo?.let { shell.app.files.load(it, 320) }
        return withContext(Dispatchers.IO) {
            val name = plain(pet.name).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "pet" }
            val file = File(shell.app.cacheDir, "share/$name-$today.pdf").apply { parentFile?.mkdirs() }
            file.outputStream().use { writeReport(it, library, pet, chosen.toSet(), from, today, settings, photo) }
            file
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) shell.run {
            busy = true
            try {
                val file = make()
                withContext(Dispatchers.IO) { (shell.app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("This file cannot be written.")).use { out -> file.inputStream().use { it.copyTo(out) } } }
                shell.say("Saved")
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f)) {
            SubPage("Report") {
                if (pets.size > 1) Ask("About whom?") { Chips { for (one in pets) Chip(one.name, one.id == id, leading = { Avatar(one, androidx.compose.ui.unit.Dp(26f)) }) { id = one.id } } }
                Ask("For whom?") {
                    Segments(listOf("The vet", "A sitter"), if (chosen.toSet() == forVet) 0 else if (chosen.toSet() == forSitter) 1 else -1) { chosen = (if (it == 0) forVet else forSitter).toList() }
                }
                Ask("From when?") { Segments(listOf("3 months", "1 year", "All"), range) { range = it } }
                Muted("${remember(library.entries, pet, from) { library.reportEntries(pet, from) }} from that time")
                Card(spacing = androidx.compose.ui.unit.Dp(0f)) {
                    Heading("What is in it")
                    for (part in Part.entries) Toggle(part.label, part in chosen) { on -> chosen = if (on) chosen + part else chosen - part }
                }
                Muted("The PDF is made on this phone. You decide where it goes.")
            }
        }
        BottomAction {
            Button("Save", Modifier.weight(1f), Icons.Folder, enabled = !busy && chosen.isNotEmpty()) { shell.fetch(save, "${pet.name}-$today.pdf") }
            Button("Share", Modifier.weight(1f), Icons.Share, primary = true, enabled = !busy && chosen.isNotEmpty()) {
                busy = true
                shell.run { try { shell.share(listOf(make()), "Report about ${pet.name}") } finally { busy = false } }
            }
        }
    }
}
