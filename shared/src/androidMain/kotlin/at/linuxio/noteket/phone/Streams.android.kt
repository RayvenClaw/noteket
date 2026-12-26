package at.linuxio.noteket.phone

import android.net.Uri as AndroidUri
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual typealias IOException = java.io.IOException
actual typealias InputStream = java.io.InputStream
actual typealias OutputStream = java.io.OutputStream
actual typealias File = java.io.File
actual typealias Uri = AndroidUri

private const val PIECE = 64 * 1024
actual fun InputStream.buffered(): InputStream = java.io.BufferedInputStream(this, PIECE)
actual fun OutputStream.buffered(): OutputStream = java.io.BufferedOutputStream(this, PIECE)

actual val File.name: String get() = getName()
actual val File.path: String get() = getPath()
actual val File.isFile: Boolean get() = isFile()
actual val File.isDirectory: Boolean get() = isDirectory()
actual fun File.inside(): List<File> = listFiles().orEmpty().toList()
actual fun File.deleteAll() { deleteRecursively() }
actual fun File.input(): InputStream = inputStream()
actual fun File.output(): OutputStream = outputStream()
actual fun File.store(content: (OutputStream) -> Unit) = outputStream().use { out ->
    content(out)
    out.fd.sync()
}

actual fun File.uri(): Uri = AndroidUri.fromFile(this)
actual fun Uri.file(): File? = if (scheme == "file") path?.let(::File) else null

actual val diskThreads: CoroutineDispatcher = Dispatchers.IO

actual fun millis() = System.currentTimeMillis()
actual fun awake() = SystemClock.elapsedRealtime()

actual class Guard {
    actual fun <T> hold(work: () -> T): T = synchronized(this) { work() }
}

actual fun warn(text: String, cause: Throwable?) { Log.w("noteket", text, cause) }
