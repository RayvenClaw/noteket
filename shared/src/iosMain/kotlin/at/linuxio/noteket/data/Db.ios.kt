package at.linuxio.noteket.data

import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.NativeSQLiteDriver
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.path

fun Db.Companion.open(folder: File): Db =
    Room.databaseBuilder<Db>(File(folder, NAME).path).setDriver(NativeSQLiteDriver()).setQueryCoroutineContext(diskThreads).build()

actual suspend fun <T> Db.whole(work: suspend () -> T): T = useWriterConnection { it.immediateTransaction { work() } }

actual fun databaseTrouble(e: Exception): String? = if (e is SQLiteException) e.message.orEmpty() else null
