package at.linuxio.noteket.ui

import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.NotReadable
import at.linuxio.noteket.phone.Uri

/** What the app can be opened for: by a notification, a widget, or a shortcut on its icon. */
enum class Order { PLAN, PET, FOOD, TICK, BACKUP, PLANNER, WEIGH, ADD }

suspend fun Shell.obey(order: Order, id: Long) {
    val library = repo.now()
    when (order) {
        Order.PLAN -> if (library.plan(id) != null) go(Page.OnePlan(id))
        Order.PET -> if (library.pet(id) != null) go(Page.OnePet(id))
        Order.FOOD -> go(if (library.food(id) != null) Page.FoodForm(id) else Page.Foods)
        Order.TICK -> library.plan(id)?.takeIf { it.open }?.let {
            app.reminders.done(id)
            finish(library, it)
        }
        Order.BACKUP -> go(Page.BackupPage)
        Order.PLANNER -> go(Page.Planner)
        Order.WEIGH -> if (library.pets.isNotEmpty()) go(Page.EntryForm(Kind.WEIGHT))
        Order.ADD -> if (library.pets.isNotEmpty()) adding = 0
    }
}

/** Pictures and PDFs from another app: they are taken in at once, because the right to read them may end soon. */
suspend fun Shell.receive(files: List<Uri>) {
    if (repo.now().pets.isEmpty()) return say("Add a pet first, then share it again.")
    val some = files.take(20)
    if (some.isEmpty()) return say("There is no picture in it.")
    run {
        val taken = mutableListOf<Attachment>()
        var trouble: NotReadable? = null
        // one that cannot be read does not take the others with it
        for (file in some) try { taken += app.files.take(file) } catch (e: NotReadable) { trouble = e }
        if (taken.isEmpty()) throw trouble!!
        shared = taken
        unread = files.size - taken.size
        adding = 0
    }
}
