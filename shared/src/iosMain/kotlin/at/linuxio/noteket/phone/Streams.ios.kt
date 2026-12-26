@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package at.linuxio.noteket.phone

import kotlin.time.Clock
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSFileManager
import platform.Foundation.NSLog
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSURL
import platform.posix.CLOCK_MONOTONIC_RAW
import platform.posix.clock_gettime_nsec_np
import platform.posix.FILE
import platform.posix.F_FULLFSYNC
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.errno
import platform.posix.fclose
import platform.posix.fcntl
import platform.posix.ferror
import platform.posix.fflush
import platform.posix.fileno
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fsync
import platform.posix.fwrite
import platform.posix.rename
import platform.posix.stat
import platform.posix.strerror
import kotlinx.cinterop.toKString

actual open class IOException actual constructor(message: String?, cause: Throwable?) : Exception(message, cause) {
    actual constructor(message: String?) : this(message, null)
}

actual abstract class InputStream actual constructor() : AutoCloseable {
    actual abstract fun read(): Int

    actual open fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var n = 0
        while (n < len) {
            val next = read()
            if (next < 0) break
            b[off + n++] = next.toByte()
        }
        return if (n == 0) -1 else n
    }

    actual override fun close() = Unit
}

actual abstract class OutputStream actual constructor() : AutoCloseable {
    actual abstract fun write(b: Int)
    actual open fun write(b: ByteArray, off: Int, len: Int) { for (i in off until off + len) write(b[i].toInt()) }
    actual open fun flush() = Unit
    actual override fun close() = Unit
}

private const val PIECE = 64 * 1024

private class BufferedInput(private val from: InputStream) : InputStream() {
    private val piece = ByteArray(PIECE)
    private var at = 0
    private var end = 0

    private fun more(): Boolean {
        if (at < end) return true
        at = 0
        end = from.read(piece, 0, PIECE).coerceAtLeast(0)
        return end > 0
    }

    override fun read(): Int = if (more()) piece[at++].toInt() and 0xff else -1

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (at == end && len >= PIECE) return from.read(b, off, len)
        if (!more()) return -1
        val n = minOf(len, end - at)
        piece.copyInto(b, off, at, at + n)
        at += n
        return n
    }

    override fun close() = from.close()
}

private class BufferedOutput(private val out: OutputStream) : OutputStream() {
    private val piece = ByteArray(PIECE)
    private var size = 0

    private fun empty() {
        if (size > 0) out.write(piece, 0, size)
        size = 0
    }

    override fun write(b: Int) {
        if (size == PIECE) empty()
        piece[size++] = b.toByte()
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len > PIECE - size) empty()
        if (len >= PIECE) return out.write(b, off, len)
        b.copyInto(piece, size, off, off + len)
        size += len
    }

    override fun flush() {
        empty()
        out.flush()
    }

    override fun close() = out.use { empty() }
}

actual fun InputStream.buffered(): InputStream = BufferedInput(this)
actual fun OutputStream.buffered(): OutputStream = BufferedOutput(this)

/** What is written lies in the memory. */
class Bytes : OutputStream() {
    private var all = ByteArray(1024)
    private var size = 0

    private fun room(n: Int) { if (size + n > all.size) all = all.copyOf(maxOf(size + n, all.size * 2)) }

    override fun write(b: Int) {
        room(1)
        all[size++] = b.toByte()
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        room(len)
        b.copyInto(all, size, off, off + len)
        size += len
    }

    fun done(): ByteArray = all.copyOf(size)
}

private fun trouble(what: String) = IOException("$what: ${strerror(errno)?.toKString()}")

private fun opened(path: String, mode: String): CPointer<FILE> = fopen(path, mode) ?: throw trouble(if (mode == "rb") "This file cannot be opened" else "This file cannot be written")

private class FileInput(path: String) : InputStream() {
    private var file: CPointer<FILE>? = opened(path, "rb")
    private val one = ByteArray(1)

    override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val from = file ?: throw IOException("This file is closed already.")
        val n = b.usePinned { fread(it.addressOf(off), 1u, len.convert(), from) }.toInt()
        if (n == 0) return if (ferror(from) != 0) throw trouble("This file cannot be read") else -1
        return n
    }

    override fun close() {
        file?.let { fclose(it) }
        file = null
    }
}

private class FileOutput(path: String) : OutputStream() {
    private var file: CPointer<FILE>? = opened(path, "wb")

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len == 0) return
        val to = file ?: throw IOException("This file is closed already.")
        if (b.usePinned { fwrite(it.addressOf(off), 1u, len.convert(), to) }.toInt() != len) throw trouble("This file cannot be written")
    }

    override fun flush() { file?.let { if (fflush(it) != 0) throw trouble("This file cannot be written") } }

    /** Down to the disk. Not every file system knows the thorough way. */
    fun sync() {
        val open = file ?: throw IOException("This file is closed already.")
        flush()
        val number = fileno(open)
        if (fcntl(number, F_FULLFSYNC) == -1 && fsync(number) != 0) throw trouble("This file cannot be written")
    }

    override fun close() {
        val done = file ?: return
        file = null
        // what was still in the memory is written now, which can fail as well
        if (fclose(done) != 0) throw trouble("This file cannot be written")
    }
}

actual class File actual constructor(path: String) {
    internal val at = path
    actual constructor(parent: File, child: String) : this("${parent.at.trimEnd('/')}/$child")

    internal fun <T> about(work: (stat) -> T): T? = memScoped {
        val info = alloc<stat>()
        if (stat(at, info.ptr) == 0) work(info) else null
    }

    actual fun length(): Long = about { it.st_size } ?: 0
    actual fun lastModified(): Long = about { it.st_mtimespec.tv_sec * 1000 + it.st_mtimespec.tv_nsec / 1_000_000 } ?: 0
    actual fun delete(): Boolean = NSFileManager.defaultManager.removeItemAtPath(at, null)
    actual fun mkdirs(): Boolean = NSFileManager.defaultManager.createDirectoryAtPath(at, true, null, null)
    actual fun renameTo(dest: File): Boolean = rename(at, dest.at) == 0
    override fun equals(other: Any?) = other is File && other.at == at
    override fun hashCode() = at.hashCode()
    override fun toString() = at
}

actual val File.name: String get() = at.trimEnd('/').substringAfterLast('/')
actual val File.path: String get() = at
actual val File.isFile: Boolean get() = about { it.st_mode.toInt() and S_IFMT == S_IFREG } ?: false
actual val File.isDirectory: Boolean get() = about { it.st_mode.toInt() and S_IFMT == S_IFDIR } ?: false
actual fun File.inside(): List<File> = NSFileManager.defaultManager.contentsOfDirectoryAtPath(at, null).orEmpty().map { File(this, it as String) }
actual fun File.deleteAll() { delete() }
actual fun File.input(): InputStream = FileInput(at)
actual fun File.output(): OutputStream = FileOutput(at)
actual fun File.store(content: (OutputStream) -> Unit) = FileOutput(at).use {
    content(it)
    it.sync()
}

actual abstract class Uri { actual abstract override fun toString(): String }

/** An address of the phone. Those from outside of the app can be read only between two calls, see [IosDisk]. */
class Link(val url: NSURL) : Uri() {
    override fun toString() = url.absoluteString.orEmpty()
}

val Uri.url: NSURL get() = (this as Link).url

actual fun File.uri(): Uri = Link(NSURL.fileURLWithPath(at))
actual fun Uri.file(): File? = url.path?.let(::File)

actual val diskThreads: CoroutineDispatcher = Dispatchers.IO

actual fun millis() = Clock.System.now().toEpochMilliseconds()
/** On Apple's systems this clock goes on while the phone sleeps. */
actual fun awake(): Long = (clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW.convert()) / 1_000_000u).toLong()

actual class Guard {
    private val lock = NSRecursiveLock()
    actual fun <T> hold(work: () -> T): T {
        lock.lock()
        try {
            return work()
        } finally {
            lock.unlock()
        }
    }
}

actual fun warn(text: String, cause: Throwable?) { NSLog("noteket: %@", (if (cause == null) text else "$text: $cause").let { it as Any } as platform.Foundation.NSString) }
