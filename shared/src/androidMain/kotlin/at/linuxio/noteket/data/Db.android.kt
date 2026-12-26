package at.linuxio.noteket.data

import android.content.Context
import android.database.SQLException
import androidx.room.Room
import androidx.room.withTransaction

fun Db.Companion.open(context: Context, name: String = NAME): Db = Room.databaseBuilder(context, Db::class.java, name).build()

actual suspend fun <T> Db.whole(work: suspend () -> T): T = withTransaction { work() }

actual fun databaseTrouble(e: Exception): String? = if (e is SQLException) e.message.orEmpty() else null
