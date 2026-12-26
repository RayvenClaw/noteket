package at.linuxio.noteket.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.backup.Contents
import at.linuxio.noteket.backup.Found
import at.linuxio.noteket.backup.Names
import at.linuxio.noteket.backup.NeedsPassphrase
import at.linuxio.noteket.backup.WrongPassphrase
import at.linuxio.noteket.data.BackupEvery
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.csv
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.text
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun at(millis: Long): LocalDateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()

fun size(bytes: Long) = when {
    bytes < 1000 -> "$bytes bytes"
    bytes < 1_000_000 -> "${bytes / 1000} kB"
    bytes < 1_000_000_000 -> "%.1f MB".format(bytes / 1e6)
    else -> "%.2f GB".format(bytes / 1e9)
}

/** How things stand with the backups: the word for it, more about it, and whether it is well. */
class BackupState(val text: String, val more: String, val good: Boolean)

@Composable
fun backupState(): BackupState {
    val memory by shell.app.store.memory.collectAsState()
    val some = memory.backupAt > 0 && memory.backupName.isNotEmpty()
    return when {
        memory.backupError.isNotEmpty() -> BackupState("The last backup did not work", memory.backupError, false)
        some -> BackupState("Everything is backed up", parts(at(memory.backupAt).near(today), size(memory.backupSize), if (memory.changed > memory.backedUp) "changed since then" else null), true)
        else -> BackupState("No backup yet", "The first one is made by itself, soon after you have entered something.", true)
    }
}

@Composable
fun BackupNow(primary: Boolean = false) {
    val shell = shell
    val backup = shell.app.backup
    val busy = backup.progress.collectAsState().value != null
    Button(if (busy) "Working…" else "Back up now", Modifier.fillMaxWidth(), Icons.Backup, primary = primary, enabled = !busy && !library.empty) {
        shell.run { backup.run(); shell.say("Backed up and checked") }
    }
}

@Composable
fun BackupPage() = SubPage("Backup") {
    val shell = shell
    val backup = shell.app.backup
    val store = shell.app.store
    val settings = settings
    val library = library
    val memory by store.memory.collectAsState()
    val progress by backup.progress.collectAsState()
    val busy = progress != null
    var found by remember { mutableStateOf<List<Found>?>(null) }
    // written down again by each backup, and by another folder
    LaunchedEffect(memory.backupAt, memory.backupName, settings.backupFolder) { found = runCatching { backup.list() }.getOrNull() }

    val restore = rememberRestore()
    val choose = rememberLauncherForActivityResult(BackupFile()) { uri -> if (uri != null) restore(uri) }
    val folder = rememberLauncherForActivityResult(LocalTree()) { uri ->
        if (uri != null) {
            val resolver = shell.app.contentResolver
            val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { resolver.takePersistableUriPermission(uri, both) }.onSuccess {
                settings.backupFolder?.let { old -> if (old != uri.toString()) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), both) } }
                store.settings { it.copy(backupFolder = uri.toString()) }
                if (!library.empty) shell.run { backup.run(); shell.say("Backed up to ${backup.place().label}") }
            }.onFailure { shell.say("This folder cannot be used. Choose another one.") }
        }
    }

    @Composable
    fun RestoreCard() = Card(spacing = 2.dp) {
        Heading("Restore")
        Muted(if (library.empty) "Choose the newest file from Download/noteket, or from wherever your backups go. You see what is in it before anything happens." else "A backup takes the place of everything in the app. Before that you see what is in it.")
        for (one in found.orEmpty().take(8)) NavRow(Names.at(one.name)?.near(today) ?: one.name, parts(size(one.size), if (one.name.endsWith(".zip")) null else "encrypted"), Icons.History) { if (!busy) restore(one.uri) }
        Button("Choose a file", Modifier.fillMaxWidth(), Icons.Folder, primary = library.empty, enabled = !busy) { shell.fetch(choose, arrayOf("application/zip", "application/octet-stream", "*/*")) }
        remember(memory.changed) { backup.beforeRestore() }?.let { before ->
            NavRow("What was there before", "Undo the last restoring, from ${Names.at(before.name)?.near(today)}", Icons.Undo) { if (!busy) restore(before.uri) }
        }
    }
    // on a new phone that is what one is here for
    if (library.empty) RestoreCard()
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val state = backupState()
            Badge(if (state.good) Icons.Shield else Icons.Alert, 48.dp, if (state.good) look.accentSoft else look.dangerBg, if (state.good) look.accentText else look.danger)
            Column(Modifier.weight(1f)) {
                Text(state.text, color = look.text, style = Type.heading)
                Muted(state.more)
            }
        }
        progress?.let { Bar(it) }
        BackupNow(primary = true)
    }
    Card {
        Heading("By itself")
        Segments(BackupEvery.entries.map { it.label }, settings.backupEvery.ordinal) { i -> store.settings { it.copy(backupEvery = BackupEvery.entries[i]) } }
        Muted(if (settings.backupEvery == BackupEvery.NEVER) "Nothing is backed up unless you do it yourself." else "Whenever something has changed. Each backup is one file with everything, pictures too, and is read again after it was written.")
        Ask("Keep the newest") { Chips { for (n in listOf(3, 5, 10, 30)) Chip("$n", settings.backupKeep == n) { store.settings { it.copy(backupKeep = n) } } } }
        Muted("The last one of each of the past three months stays as well.")
    }
    Card(spacing = 6.dp) {
        Heading("Where")
        NavRow(remember(settings.backupFolder) { backup.place().label }, if (settings.backupFolder == null) "On this phone. The files stay if the app is removed." else "The folder you chose", Icons.Folder) { shell.fetch(folder, null) }
        Muted("If the phone is lost, so are the files on it. Choose a folder on a memory card, or one that an app like Syncthing copies to your computer.")
        if (settings.backupFolder != null) TextButton("Use Download/noteket again") { store.settings { it.copy(backupFolder = null) } }
    }
    Card(spacing = 6.dp) {
        val sealed = memory.sealedKey.isNotEmpty()
        Heading("Passphrase")
        Muted(if (sealed) "New backups are encrypted. Without the passphrase nobody can read them, you neither." else "Backups can be opened by anybody who gets the file. With a passphrase they are encrypted.")
        Button(if (busy) "Working…" else if (sealed) "Change the passphrase" else "Set a passphrase", Modifier.fillMaxWidth(), Icons.Lock, enabled = !busy) { shell.askPassphrase() }
        if (sealed) Button("Do not encrypt any more", Modifier.fillMaxWidth(), enabled = !busy) { shell.run { backup.setPassphrase(null); shell.say("New backups are not encrypted") } }
    }
    if (!library.empty) RestoreCard()
    val table = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) shell.run {
            withContext(Dispatchers.IO) {
                val out = shell.app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("This file cannot be written.")
                out.use { it.write(library.csv(settings.currency).toByteArray()) }
            }
            shell.say("Saved")
        }
    }
    Card(spacing = 2.dp) {
        Heading("For other programs")
        NavRow("Save all entries as a table", "A CSV file for LibreOffice or Excel", Icons.Doc) { shell.fetch(table, "noteket-${LocalDate.now()}.csv") }
        Muted("The backup itself is an ordinary ZIP file, if it has no passphrase: noteket.json with all texts, and your pictures.")
    }
}

/** Begins where the backups are, if nobody has chosen another folder. */
private class BackupFile : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>) = super.createIntent(context, input).putExtra(
        DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/noteket"),
    )
}

/** Only folders of this phone: no cloud can be chosen by mistake. */
private class LocalTree : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?) = super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private fun Shell.askPassphrase() {
    question = Question("Passphrase", "At least 8 characters. Write it down somewhere: without it an encrypted backup is lost.", "Next", field = "Passphrase", typed = Typed.SECRET) { first ->
        if (first.length < 8) return@Question say("That is too short. Use at least 8 characters.")
        question = Question("Once more", "To be sure there is no typing mistake in it.", "Set it", field = "The same passphrase", typed = Typed.SECRET) { second ->
            if (first != second) return@Question say("These were two different ones. Nothing was changed.")
            say("The key is being made. That takes some seconds.")
            run {
                app.backup.setPassphrase(first)
                if (!repo.now().empty) app.backup.run()
                say("Backups are encrypted from now on")
            }
        }
    }
}

/** Reads a backup, says what is in it, and puts it in place only then. */
@Composable
private fun rememberRestore(): (Uri) -> Unit {
    val shell = shell
    val library = library
    fun ask(uri: Uri, contents: Contents, passphrase: String?) {
        val all = contents.library
        val what = listOf(
            count(all.pets.size, "pet"), count(all.entries.size, "entry", "entries"), count(contents.files.size, "picture or paper", "pictures and papers"),
        ).joinToString()
        val made = runCatching { LocalDateTime.parse(contents.made).near(LocalDate.now()) }.getOrNull()
        val lost = if (contents.lost.isEmpty()) "" else " ${count(contents.lost.size, "file")} had been missing already when it was made."
        shell.question = Question(
            "Restore this backup?", "${made?.let { "From ${it.replaceFirstChar(Char::lowercase)}: " }.orEmpty()}$what.$lost" +
                if (library.empty) "" else " It takes the place of everything that is in the app now. You can undo that afterwards.",
            "Restore",
        ) {
            shell.run {
                shell.app.backup.restore(uri, passphrase)
                shell.nav.choose(Page.Home)
                shell.say("Restored")
            }
        }
    }
    fun open(uri: Uri, passphrase: String?) {
        shell.run {
            try {
                ask(uri, shell.app.backup.check(uri, passphrase), passphrase)
            } catch (_: NeedsPassphrase) {
                shell.question = Question("This backup is encrypted", "", "Open", field = "Its passphrase", typed = Typed.SECRET) { open(uri, it) }
            } catch (e: WrongPassphrase) {
                shell.question = Question("That did not open it", e.message.orEmpty(), "Try again", field = "Its passphrase", typed = Typed.SECRET) { open(uri, it) }
            }
        }
    }
    return { open(it, null) }
}
