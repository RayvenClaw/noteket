package at.linuxio.noteket

import at.linuxio.noteket.backup.Backup
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.phone.Disk
import at.linuxio.noteket.phone.Phone

/** The parts of the app, as its pages see them. There is one of each. */
interface Core {
    val version: String
    val store: Store
    val files: Files
    val repo: Repo
    val lock: Lock
    val reminders: Reminders
    val backup: Backup
    val disk: Disk
    val phone: Phone

    /** After another choice in the settings. */
    suspend fun remind()
    /** What is seen of the app outside of it, e.g. a widget. */
    suspend fun refreshOutside()
}

interface Reminders {
    /** Whether the phone lets the app remind, as far as is known. */
    fun allowed(): Boolean
    /** Asks the phone again, and tells [then] on the main thread. */
    fun look(then: (Boolean) -> Unit)
    /** This plan is done: nothing about it needs to be seen any more. */
    fun done(planId: Long)
}
