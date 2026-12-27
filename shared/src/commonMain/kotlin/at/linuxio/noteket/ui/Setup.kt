package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.backup.Archive
import at.linuxio.noteket.data.HomePart
import at.linuxio.noteket.data.Start
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.data.homeParts
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.phone.currencyDigits
import at.linuxio.noteket.phone.words

fun Shell.openNotificationSettings() =
    open("Look for noteket in the phone's settings.") { notificationSettings() }

/** How things stand on top, then what there is, then the app itself. */
@Composable
fun SetupPage() = SubPage("Settings") {
    val shell = shell
    val settings = settings
    val store = shell.app.store
    val memory by store.memory.collectAsState()
    Card(title = "Backup") {
        val state = backupState()
        Text(state.text, color = if (state.good) look.text else look.danger, style = Type.row)
        Muted(state.more)
        BackupNow()
        NavRow("Backups and restoring", "How often, where to, passphrase", Icons.Folder) { shell.go(Page.BackupPage) }
    }
    Card(spacing = 0.dp, title = "Your pets") {
        NavRow("Vets and contacts", "Whom to call, also in an emergency", Icons.Call) { shell.go(Page.Vets) }
        NavRow("Food cupboard", "What there is, and how long it will do", Icons.Box) { shell.go(Page.Foods) }
        val gone by shell.repo.trash.all.collectAsState()
        NavRow("Recently deleted", if (gone.isEmpty()) "Bring back what you delete" else "${count(gone.size, "thing")} to bring back", Icons.Trash) { shell.go(Page.TrashPage) }
    }
    Card(spacing = 0.dp, title = "App") {
        NavRow(
            "Reminders", if (shell.mayNotify) parts("At ${settings.remindAt.text()}", if (settings.birthdays) "birthdays" else null) else "Notifications are off", Icons.Bell,
            hintColor = if (shell.mayNotify) look.muted else look.warn,
        ) { shell.go(Page.Reminders) }
        NavRow("Security", if (memory.lock && shell.app.lock.possible) "The app is locked" else "App lock, and what others see", Icons.Lock) { shell.go(Page.Security) }
        NavRow("Lists and start page", "What they show", Icons.Sort) { shell.go(Page.Lists) }
        NavRow("Colour, units and habits", "Accent colour, weights, currency, first page", Icons.Palette) { shell.go(Page.Taste) }
        Segments(listOf("System", "Light", "Dark"), settings.theme.ordinal, Modifier.padding(top = 8.dp)) { i -> store.settings { it.copy(theme = Theme.entries[i]) } }
    }
    Card(spacing = 4.dp) {
        NavRow("About", "Version ${shell.app.version}, licences, source code", Icons.Info) { shell.go(Page.About) }
    }
}

@Composable
fun RemindersPage() = SubPage("Reminders") {
    val shell = shell
    val settings = settings
    val store = shell.app.store
    if (!shell.mayNotify) Notice("Notifications are off for noteket, so nothing will remind you. Tap to turn them on.", Icons.Bell) { shell.openNotificationSettings() }
    Card(title = "What has no time of its own") {
        TimeField("Remind me at", settings.remindAt, clearable = false) { time ->
            if (time != null) {
                store.settings { it.copy(remindAt = time) }
                shell.run { shell.app.remind() }
            }
        }
        Muted("Appointments and medicine with a time come at that time.")
    }
    Card(spacing = 4.dp) {
        Toggle("Birthdays", settings.birthdays, hint = "On the day itself.") { on ->
            store.settings { it.copy(birthdays = on) }
            shell.run { shell.app.remind() }
        }
        NavRow("Sound and more", "In the phone's own settings", Icons.Bell) { shell.openNotificationSettings() }
    }
}

@Composable
fun SecurityPage() = SubPage("Security") {
    val shell = shell
    val store = shell.app.store
    val memory by store.memory.collectAsState()
    LockCard()
    Card {
        Toggle(words.hide, memory.secure, hint = words.hideHint) { on -> store.memory { it.copy(secure = on) } }
    }
}

/** What lists and the start page show. */
@Composable
fun ListsPage() = SubPage("Lists and start page") {
    val store = shell.app.store
    val settings = settings
    Card(spacing = 4.dp, title = "Entries in lists") {
        Toggle("Compact", settings.compact, hint = "Without pictures and notes, more on one screen") { on -> store.settings { it.copy(compact = on) } }
    }
    var ordering by rememberSaveable { mutableStateOf(false) }
    if (ordering) Column {
        CardTitle("On the start page", Modifier.padding(bottom = 8.dp))
        val all = settings.homeParts()
        all.forEachIndexed { at, part ->
            OrderRow(part.label, at > 0, at < all.lastIndex) { by ->
                store.settings { it.copy(homeOrder = all.toMutableList().apply { this[at] = all[at + by]; this[at + by] = part }.map(HomePart::name)) }
            }
        }
    } else Card(spacing = 4.dp, title = "On the start page") {
        Toggle("Running low", settings.homeFood, hint = "Food and medicine that is used up soon") { on -> store.settings { it.copy(homeFood = on) } }
        Toggle("Weight", settings.homeWeight, hint = "If a pet loses or gains too much") { on -> store.settings { it.copy(homeWeight = on) } }
        Toggle("Coming up", settings.homeComing, hint = "Plans of the next weeks, and birthdays") { on -> store.settings { it.copy(homeComing = on) } }
        Toggle("Lately", settings.homeLately, hint = "The newest entries, at the end") { on -> store.settings { it.copy(homeLately = on) } }
    }
    Button(if (ordering) "Done" else "Change the order", Modifier.fillMaxWidth(), if (ordering) Icons.Check else Icons.Sort) { ordering = !ordering }
}

@Composable
fun TastePage() = SubPage("Colour, units and habits") {
    val store = shell.app.store
    val settings = settings
    Card(title = "Accent colour") {
        HuePicker(settings.hue) { hue -> store.settings { it.copy(hue = hue) } }
    }
    Card(title = "First page") {
        Muted("After opening the app")
        Segments(Start.entries.map { it.label }, settings.start.ordinal) { i -> store.settings { it.copy(start = Start.entries[i]) } }
    }
    Card(title = "Units") {
        Segments(listOf("g and kg", "oz and lb"), if (settings.imperial) 1 else 0) { i -> store.settings { it.copy(imperial = i == 1) } }
        CurrencyField(settings.currency) { code -> store.settings { it.copy(currency = code) } }
    }
}

@Composable
private fun CurrencyField(currency: String, onChange: (String) -> Unit) = Ask("Currency") {
    val shell = shell
    val usual = remember(currency) { (listOf("EUR", "CHF", "USD", "GBP") + currency).distinct() }
    Chips {
        for (code in usual) Chip(code, code == currency) { onChange(code) }
        Chip("Another", icon = Icons.Edit) {
            shell.question = Question("Currency", "Its three letters, e.g. SEK. Amounts that are there stay the same numbers.", "Use it", field = "Code", typed = Typed.CODE) { text ->
                val code = text.trim().uppercase()
                if (currencyDigits(code) != null) onChange(code) else shell.say("There is no currency $code.")
            }
        }
    }
}

// ---- about ----

/** Where everybody finds what the app is made from, as its licence promises. */
private const val SOURCE = "https://github.com/RayvenClaw/noteket"

@Composable
fun AboutPage() = SubPage("About noteket") {
    val shell = shell
    val library = library
    Card(title = "Only on this phone") {
        Label(words.noNetwork)
        Muted("Pictures are stored without the place where they were taken. ${words.cloud} A map, a call, a mail or a web page opens in another app, and only when you tap on it.")
    }
    Card(spacing = 2.dp, title = "In the app") {
        val files = library.attachments.sumOf { it.size }
        Fact("Pets", "${library.pets.size}")
        Fact("Entries", "${library.entries.size}")
        Fact("Pictures and papers", parts("${library.attachments.size}", size(files)))
        Fact("Version", shell.app.version)
        Fact("Format of backups", "${Archive.FORMAT}")
    }
    Card(spacing = 6.dp, title = "Not a vet") {
        Muted("Body condition, human years, when a heat is likely, and what is said about weights and breaths are rules of thumb. If you are worried, call your vet.")
    }
    Card(spacing = 6.dp, title = "Made with") {
        Muted(words.madeWith)
    }
    Card(spacing = 0.dp, title = "Licences") {
        Muted("Copyright (C) 2026 RayvenClaw", Modifier.padding(top = 6.dp))
        Muted("noteket is free software under the GNU General Public License, version 3 only: you may use it, change it and pass it on under the same terms. It comes without any warranty.", Modifier.padding(top = 6.dp))
        NavRow("Source code", SOURCE.removePrefix("https://"), Icons.Folder) { shell.open("There is no browser on this phone.") { web(SOURCE) } }
        words.licences.forEachIndexed { i, licence -> NavRow(licence.title, icon = Icons.Doc) { shell.go(Page.OneLicence(i)) } }
    }
}

/** The text of a licence. Some are long: only what is seen is made. */
@Composable
fun LicencePage(at: Int) {
    val shell = shell
    val licence = words.licences.getOrNull(at) ?: return
    val paragraphs = remember(at) { flowing(licence.text) }
    Column(Modifier.fillMaxSize()) {
        TopBar(licence.title, { shell.back() })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Sizes.pad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(paragraphs) { Muted(it) }
        }
    }
}

/** Paragraphs of a text that was broken into lines of some 75 letters. A line that ends early was meant to end there. */
internal fun flowing(text: String): List<String> = text.split(Regex("\n\\s*\n")).map { paragraph ->
    val lines = paragraph.lines()
    buildString {
        lines.forEachIndexed { i, line ->
            append(line.trim())
            if (i < lines.lastIndex) append(if (line.length < 55) '\n' else ' ')
        }
    }.trim()
}.filter { it.isNotEmpty() }
