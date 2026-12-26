package at.linuxio.noteket.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.BuildConfig
import at.linuxio.noteket.backup.Archive
import at.linuxio.noteket.data.Start
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.text
import java.util.Currency

fun Shell.openNotificationSettings() =
    open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName), "Look for noteket in the phone's settings.")

/** How things stand on top, then what there is, then the app itself. */
@Composable
fun SetupPage() = SubPage("Settings") {
    val shell = shell
    val settings = settings
    val store = shell.app.store
    val memory by store.memory.collectAsState()
    Card {
        val state = backupState()
        Heading("Backup")
        Label(state.text, color = if (state.good) look.text else look.danger)
        Muted(state.more)
        BackupNow()
        NavRow("Backups and restoring", "How often, where to, passphrase", Icons.Folder) { shell.go(Page.BackupPage) }
    }
    Card(spacing = 0.dp) {
        Heading("Your pets")
        NavRow("Vets and contacts", "Whom to call, also in an emergency", Icons.Call) { shell.go(Page.Vets) }
        NavRow("Food cupboard", "What there is, and how long it will do", Icons.Box) { shell.go(Page.Foods) }
        val gone by shell.repo.trash.all.collectAsState()
        NavRow("Recently deleted", if (gone.isEmpty()) "Bring back what you delete" else "${count(gone.size, "thing")} to bring back", Icons.Trash) { shell.go(Page.TrashPage) }
    }
    Card(spacing = 0.dp) {
        Heading("App")
        NavRow(
            "Reminders", if (shell.mayNotify) parts("At ${settings.remindAt.text()}", if (settings.birthdays) "birthdays" else null) else "Notifications are off", Icons.Bell,
            hintColor = if (shell.mayNotify) look.muted else look.warn,
        ) { shell.go(Page.Reminders) }
        NavRow("Security", if (memory.lock && shell.app.lock.possible) "The app is locked" else "App lock, screenshots", Icons.Lock) { shell.go(Page.Security) }
        NavRow("Lists and start page", "What they show", Icons.Sort) { shell.go(Page.Lists) }
        NavRow("Colour, units and habits", "Accent colour, weights, currency, first page", Icons.Palette) { shell.go(Page.Taste) }
        Segments(listOf("System", "Light", "Dark"), settings.theme.ordinal, Modifier.padding(top = 8.dp)) { i -> store.settings { it.copy(theme = Theme.entries[i]) } }
    }
    Card(spacing = 4.dp) {
        LinkRow("About", "noteket ${BuildConfig.VERSION_NAME}") { shell.go(Page.About) }
    }
}

@Composable
fun RemindersPage() = SubPage("Reminders") {
    val shell = shell
    val settings = settings
    val store = shell.app.store
    if (!shell.mayNotify) Notice("Notifications are off for noteket, so nothing will remind you. Tap to turn them on.", Icons.Bell) { shell.openNotificationSettings() }
    Card {
        Heading("What has no time of its own")
        TimeField("Remind me at", settings.remindAt, clearable = false, ground = look.surface) { time ->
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
        Toggle("No screenshots", memory.secure, hint = "Also hides the app's content among the recent apps.") { on -> store.memory { it.copy(secure = on) } }
    }
}

/** What lists and the start page show. */
@Composable
fun ListsPage() = SubPage("Lists and start page") {
    val store = shell.app.store
    val settings = settings
    Card(spacing = 4.dp) {
        Heading("Entries in lists")
        Toggle("Compact", settings.compact, hint = "Without pictures and notes, more on one screen") { on -> store.settings { it.copy(compact = on) } }
    }
    Card(spacing = 4.dp) {
        Heading("On the start page")
        Toggle("Running low", settings.homeFood, hint = "Food that is used up soon") { on -> store.settings { it.copy(homeFood = on) } }
        Toggle("Weight", settings.homeWeight, hint = "If a pet loses or gains too much") { on -> store.settings { it.copy(homeWeight = on) } }
        Toggle("Coming up", settings.homeComing, hint = "Plans of the next weeks, and birthdays") { on -> store.settings { it.copy(homeComing = on) } }
        Toggle("Lately", settings.homeLately, hint = "The newest entries") { on -> store.settings { it.copy(homeLately = on) } }
    }
}

@Composable
fun TastePage() = SubPage("Colour, units and habits") {
    val store = shell.app.store
    val settings = settings
    Card {
        Heading("Accent colour")
        HuePicker(settings.hue) { hue -> store.settings { it.copy(hue = hue) } }
    }
    Card {
        Heading("First page")
        Muted("After opening the app")
        Segments(Start.entries.map { it.label }, settings.start.ordinal) { i -> store.settings { it.copy(start = Start.entries[i]) } }
    }
    Card {
        Heading("Units")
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
                if (runCatching { Currency.getInstance(code) }.isSuccess) onChange(code) else shell.say("There is no currency $code.")
            }
        }
    }
}

// ---- about ----

@Composable
fun AboutPage() = SubPage("About noteket") {
    val shell = shell
    val library = library
    Card {
        Heading("Only on this phone")
        Label("noteket has no account, no server, no advertising and no statistics. It does not even have the permission to use the internet: Android itself keeps it from sending anything.")
        Muted("Pictures are stored without the place where they were taken. Android's own cloud backup leaves this app out. A map, a call or a mail opens in another app, and only when you tap on it.")
    }
    Card(spacing = 2.dp) {
        Heading("In the app")
        val files = library.attachments.sumOf { it.size }
        Fact("Pets", "${library.pets.size}")
        Fact("Entries", "${library.entries.size}")
        Fact("Pictures and papers", parts("${library.attachments.size}", size(files)))
        Fact("Version", BuildConfig.VERSION_NAME)
        Fact("Format of backups", "${Archive.FORMAT}")
    }
    Card(spacing = 6.dp) {
        Heading("Not a vet")
        Muted("Body condition, human years and what is said about weights are rules of thumb. If you are worried, call your vet.")
    }
    Card(spacing = 6.dp) {
        Heading("Made with")
        Muted("Kotlin, Jetpack Compose and Room (Apache License 2.0), and icons by Lucide (ISC License).")
    }
}
