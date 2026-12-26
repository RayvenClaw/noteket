package at.linuxio.noteket.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.App
import at.linuxio.noteket.data.Trash
import at.linuxio.noteket.logic.away
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.remind.NextWidget

/** All there is to see while the app is shut. */
@Composable
fun LockedPage() {
    val lock = (LocalContext.current.applicationContext as App).lock
    val activity = LocalActivity.current
    val ask = { activity?.let { lock.ask(it, "Open noteket", lock::open) } }
    LaunchedEffect(Unit) { ask() }
    Column(Modifier.fillMaxSize().background(look.bg).padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.size(88.dp).background(look.accentSoft, CircleShape), Alignment.Center) { Pic(Icons.Lock, look.accentText, 40.dp) }
        Text("noteket is locked", color = look.text, style = Type.bar.strong(), textAlign = TextAlign.Center)
        Button("Unlock", Modifier.padding(top = 8.dp), primary = true) { ask() }
    }
}

@Composable
fun LockCard() = Card(spacing = 8.dp) {
    val shell = shell
    val activity: Activity? = LocalActivity.current
    val lock = shell.app.lock
    val store = shell.app.store
    val memory by store.memory.collectAsState()
    Toggle("Lock the app", memory.lock && lock.possible, hint = "Opens with your fingerprint, face or the phone's PIN. The list of recent apps shows nothing of noteket then.") { on ->
        if (!lock.possible) shell.say("Set a screen lock in the phone's settings first.")
        // whoever changes it must be able to open it
        else if (activity != null) lock.ask(activity, if (on) "Lock noteket" else "Leave noteket open") {
            lock.set(on)
            shell.run { NextWidget.refresh(shell.app, shell.repo.now()) }
        }
    }
    if (lock.on) {
        Muted("Lock again after")
        val times = listOf(0, 30, 5 * 60, 15 * 60)
        Segments(listOf("At once", "30 s", "5 min", "15 min"), times.indexOf(memory.lockAfter)) { i -> store.memory { it.copy(lockAfter = times[i]) } }
    }
    if (!lock.possible) Notice("This phone has no screen lock. The app can use only what the phone has.", Icons.Lock) { shell.open(Intent(Settings.ACTION_SECURITY_SETTINGS), "Look for the screen lock in the phone's settings.") }
}

/** What was deleted lately, to take it back. */
@Composable
fun TrashPage() = SubPage("Recently deleted") {
    val shell = shell
    val trash = shell.repo.trash
    val all by trash.all.collectAsState()
    if (all.isEmpty()) {
        Empty(Icons.Trash, "Nothing here", "What you delete can be brought back from here for ${Trash.DAYS} days, with its pictures.")
        return@SubPage
    }
    Muted("Everything here is gone for good ${Trash.DAYS} days after it was deleted.")
    for (gone in all) Card(spacing = 10.dp) {
        val what = gone.what
        Column {
            Text(gone.title.ifBlank { "Something" }, color = look.text, style = Type.item)
            Text(
                parts(
                    "deleted ${gone.at.toLocalDate().away(today)}",
                    count(what.entries.size, "entry", "entries").takeIf { what.pets.isNotEmpty() },
                    pictures(what.attachments.size).takeIf { what.attachments.isNotEmpty() && what.pets.isEmpty() },
                ),
                color = look.muted, style = Type.small,
            )
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Button("Bring back", Modifier.weight(1.4f), Icons.Undo) { shell.run { shell.repo.bringBack(gone); shell.say("It is back") } }
            Button("Delete", Modifier.weight(1f), danger = true) {
                shell.question = Question("Delete for good?", "${gone.title} cannot be brought back after that.", "Delete", danger = true) { shell.run { trash.drop(gone.id) } }
            }
        }
    }
}
