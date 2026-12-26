package at.linuxio.noteket.phone

import kotlinx.coroutines.CoroutineDispatcher

// What Java has and an iPhone has not. On Android these are Java's own classes, so nothing about files and backups is another there.

expect open class IOException(message: String?, cause: Throwable?) : Exception {
    constructor(message: String?)
}

expect abstract class InputStream() : AutoCloseable {
    /** The next byte, or -1 at the end. */
    abstract fun read(): Int
    /** How many bytes there were, or -1 at the end. */
    open fun read(b: ByteArray, off: Int, len: Int): Int
    override fun close()
}

expect abstract class OutputStream() : AutoCloseable {
    abstract fun write(b: Int)
    open fun write(b: ByteArray, off: Int, len: Int)
    open fun flush()
    override fun close()
}

expect fun InputStream.buffered(): InputStream
expect fun OutputStream.buffered(): OutputStream

fun OutputStream.write(bytes: ByteArray) = write(bytes, 0, bytes.size)

/** All that is left of it. [each] sees every piece before it goes on. */
fun InputStream.pour(out: OutputStream, each: (ByteArray, Int) -> Unit = { _, _ -> }) {
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer, 0, buffer.size)
        if (n < 0) break
        each(buffer, n)
        out.write(buffer, 0, n)
    }
}

/** At most so many bytes; fewer only at the end. */
fun InputStream.most(most: Int): ByteArray {
    var all = ByteArray(minOf(most, 16 * 1024))
    var size = 0
    while (size < most) {
        if (size == all.size) all = all.copyOf(minOf(most.toLong(), all.size * 2L).toInt())
        val n = read(all, size, all.size - size)
        if (n < 0) break
        size += n
    }
    return if (size == all.size) all else all.copyOf(size)
}

/** Reads [first], and then what comes after it. */
class Joined(private val first: ByteArray, private val rest: InputStream) : InputStream() {
    private var at = 0
    override fun read(): Int = if (at < first.size) first[at++].toInt() and 0xff else rest.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (at == first.size || len == 0) return rest.read(b, off, len)
        val n = minOf(len, first.size - at)
        first.copyInto(b, off, at, at + n)
        at += n
        return n
    }

    override fun close() = rest.close()
}

object Nowhere : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

expect class File(path: String) {
    constructor(parent: File, child: String)
    fun length(): Long
    fun lastModified(): Long
    fun delete(): Boolean
    fun mkdirs(): Boolean
    fun renameTo(dest: File): Boolean
}

expect val File.name: String
expect val File.path: String
expect val File.isFile: Boolean
expect val File.isDirectory: Boolean
/** What lies in a folder; nothing if it is none. */
expect fun File.inside(): List<File>
expect fun File.deleteAll()
expect fun File.input(): InputStream
expect fun File.output(): OutputStream
/** Writes a file and does not come back before it really is on the disk. */
expect fun File.store(content: (OutputStream) -> Unit)

fun File.text(): String = input().use { it.most(Int.MAX_VALUE) }.decodeToString()

/** Something another app, or the phone's file chooser, has named. */
expect abstract class Uri {
    abstract override fun toString(): String
}

expect fun File.uri(): Uri
/** The file behind it, if it is one that can be read without asking anybody. */
expect fun Uri.file(): File?

/** For what waits for the disk. */
expect val diskThreads: CoroutineDispatcher

/** Milliseconds since 1970. */
expect fun millis(): Long
/** Milliseconds that go on while the phone sleeps, and do not care about a clock that is set. */
expect fun awake(): Long

/** Lets one thread in after the other. The same one may come in twice. */
expect class Guard() {
    fun <T> hold(work: () -> T): T
}

expect fun warn(text: String, cause: Throwable? = null)
