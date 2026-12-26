@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.phone

import at.linuxio.noteket.backup.BadBackup
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_COMPRESSION
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.crc32
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

// ZIP files as Java writes them on Android: each file compressed, and its size and checksum behind it. So a backup of one
// phone can be read on the other. A file of 4 GB or more would need another format; [Files.LARGEST] is far below that, and
// a whole backup that comes to it is refused before it is written wrongly.

private const val PIECE = 64 * 1024
private const val FILE = 0x04034b50
private const val BEHIND = 0x08074b50
private const val TABLE = 0x02014b50
private const val END = 0x06054b50
/** The sizes come behind the file; its name is UTF-8. */
private const val FLAGS = 0x0808
/** The first of January 1980: a ZIP file knows no earlier day, and nobody asks. */
private const val DAY = 0x0021
private const val MOST = 0xffffffffL
/** Raw, without the head and tail of zlib's own format. */
private const val WINDOW = -15

private class Little {
    val bytes = Bytes()
    fun two(n: Int) = apply { bytes.write(n); bytes.write(n ushr 8) }
    fun four(n: Int) = apply { two(n); two(n ushr 16) }
    fun four(n: Long) = four(n.toInt())
}

private class Crc {
    private var sum = crc32(0u, null, 0u)
    val value get() = sum.toLong() and MOST
    fun update(b: ByteArray, off: Int, len: Int) { if (len > 0) b.usePinned { sum = crc32(sum, it.addressOf(off).reinterpret(), len.convert()) } }
}

actual class Zip actual constructor(private val out: OutputStream) : AutoCloseable {
    private class Written(val name: ByteArray, val crc: Long, val packed: Long, val size: Long, val at: Long)

    private val all = mutableListOf<Written>()
    private var at = 0L
    private var closed = false

    private fun write(b: ByteArray, off: Int = 0, len: Int = b.size) {
        out.write(b, off, len)
        at += len
        if (at > MOST - PIECE) throw IOException("The backup would be larger than 4 GB, which this app cannot write.")
    }

    actual fun add(name: String, small: Boolean, content: (OutputStream) -> Unit) {
        val start = at
        val called = name.encodeToByteArray()
        write(Little().four(FILE).two(20).two(FLAGS).two(8).two(0).two(DAY).four(0).four(0).four(0).two(called.size).two(0).bytes.done())
        write(called)
        val from = at
        val crc = Crc()
        var size = 0L
        Deflating(if (small) Z_DEFAULT_COMPRESSION else Z_NO_COMPRESSION) { bytes, n -> write(bytes, 0, n) }.use { packing ->
            content(object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    crc.update(b, off, len)
                    size += len
                    packing.add(b, off, len)
                }
            })
            packing.finish()
        }
        val packed = at - from
        write(Little().four(BEHIND).four(crc.value).four(packed).four(size).bytes.done())
        all += Written(called, crc.value, packed, size, start)
    }

    actual override fun close() {
        if (closed) return
        closed = true
        out.use {
            val start = at
            for (one in all) {
                write(Little().four(TABLE).two(20).two(20).two(FLAGS).two(8).two(0).two(DAY).four(one.crc).four(one.packed).four(one.size).two(one.name.size).two(0).two(0).two(0).two(0).four(0).four(one.at).bytes.done())
                write(one.name)
            }
            if (all.size > 0xfffe) throw IOException("The backup has more files than this app can write.")
            write(Little().four(END).two(0).two(0).two(all.size).two(all.size).four(at - start).four(start).two(0).bytes.done())
        }
    }
}

private class Deflating(level: Int, private val out: (ByteArray, Int) -> Unit) : AutoCloseable {
    private val stream = nativeHeap.alloc<z_stream>().apply { zalloc = null; zfree = null; opaque = null }
    private val piece = ByteArray(PIECE)

    init {
        if (deflateInit2(stream.ptr, level, Z_DEFLATED, WINDOW, 8, Z_DEFAULT_STRATEGY) != Z_OK) {
            nativeHeap.free(stream)
            throw IOException("There is not enough memory to compress.")
        }
    }

    fun add(b: ByteArray, off: Int, len: Int) {
        if (len > 0) b.usePinned {
            stream.next_in = it.addressOf(off).reinterpret()
            stream.avail_in = len.convert()
            work(Z_NO_FLUSH)
        }
    }

    fun finish() {
        stream.avail_in = 0u
        work(Z_FINISH)
    }

    private fun work(flush: Int) = piece.usePinned {
        do {
            stream.next_out = it.addressOf(0).reinterpret()
            stream.avail_out = PIECE.convert()
            val answer = deflate(stream.ptr, flush)
            if (answer != Z_OK && answer != Z_STREAM_END && answer != Z_BUF_ERROR) throw IOException("Compressing did not work.")
            val n = PIECE - stream.avail_out.toInt()
            if (n > 0) out(piece, n)
        } while (stream.avail_out == 0u)
    }

    override fun close() {
        deflateEnd(stream.ptr)
        nativeHeap.free(stream)
    }
}

private fun damaged() = BadBackup("The backup is damaged.")
private fun cut() = BadBackup("The backup is not complete.")

actual class Unzip actual constructor(private val input: InputStream) : AutoCloseable {
    private val piece = ByteArray(PIECE)
    private var at = 0
    private var end = 0
    private var file: Content? = null

    actual val content: InputStream get() = file ?: throw IOException("There is no file here.")

    private fun more(): Boolean {
        if (at < end) return true
        at = 0
        end = input.read(piece, 0, PIECE).coerceAtLeast(0)
        return end > 0
    }

    private fun one(): Int = if (more()) piece[at++].toInt() and 0xff else throw cut()
    private fun two() = one() or (one() shl 8)
    private fun four() = two() or (two() shl 16)
    private fun size() = four().toLong() and MOST

    actual fun next(): String? {
        file?.let { it.pour(Nowhere) }
        file?.close()
        file = null
        // a file that is empty is no ZIP file, just as Java sees it
        if (!more()) return null
        if (four() != FILE) return null
        two()
        val flags = two()
        val way = two()
        two(); two()
        val crc = size()
        val packed = size()
        val size = size()
        val name = ByteArray(two())
        val extra = two()
        for (i in name.indices) name[i] = one().toByte()
        repeat(extra) { one() }
        if (flags and 1 != 0) throw damaged()
        val behind = flags and 8 != 0
        file = when {
            way == 8 -> Packed(behind, crc, packed, size)
            // without its size nobody knows where it ends
            way == 0 && !behind && packed == size -> Stored(crc, size)
            else -> throw damaged()
        }
        return name.decodeToString()
    }

    private abstract class Content : InputStream() {
        private val single = ByteArray(1)
        override fun read(): Int = if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xff
    }

    private inner class Stored(private val crc: Long, private var left: Long) : Content() {
        private val sum = Crc()
        private var checked = false

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left == 0L) {
                if (!checked && sum.value != crc) throw damaged()
                checked = true
                return -1
            }
            if (!more()) throw cut()
            val n = minOf(len.toLong(), left, (end - at).toLong()).toInt()
            piece.copyInto(b, off, at, at + n)
            at += n
            left -= n
            sum.update(b, off, n)
            return n
        }
    }

    private inner class Packed(private val behind: Boolean, private val crc: Long, private val packed: Long, private val size: Long) : Content() {
        private val stream = nativeHeap.alloc<z_stream>().apply { zalloc = null; zfree = null; opaque = null; next_in = null; avail_in = 0u }
        private val sum = Crc()
        private var taken = 0L
        private var given = 0L
        private var over = false
        private var open = true

        init {
            if (inflateInit2(stream.ptr, WINDOW) != Z_OK) {
                nativeHeap.free(stream)
                throw IOException("There is not enough memory to unpack.")
            }
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (over) return -1
            while (true) {
                if (!more()) throw cut()
                val had = end - at
                var n = 0
                val answer = piece.usePinned { from ->
                    b.usePinned { to ->
                        stream.next_in = from.addressOf(at).reinterpret()
                        stream.avail_in = had.convert()
                        stream.next_out = to.addressOf(off).reinterpret()
                        stream.avail_out = len.convert()
                        inflate(stream.ptr, Z_NO_FLUSH).also { n = len - stream.avail_out.toInt() }
                    }
                }
                val used = had - stream.avail_in.toInt()
                at += used
                taken += used
                given += n
                sum.update(b, off, n)
                if (answer == Z_STREAM_END) {
                    over = true
                    check()
                    return if (n == 0) -1 else n
                }
                if (answer != Z_OK && answer != Z_BUF_ERROR) throw damaged()
                if (n > 0) return n
            }
        }

        /** What stands before or behind the file must be what was there. */
        private fun check() {
            if (!behind) {
                if (sum.value != crc || taken != packed || given != size) throw damaged()
                return
            }
            // the mark in front of it may be missing
            val first = size()
            val said = if (first == BEHIND.toLong()) size() else first
            val took = size()
            // more than 4 GB would be told in 8 bytes, and nothing here is that large
            val gave = size()
            if (said != sum.value || took != taken || gave != given) throw damaged()
        }

        override fun close() {
            if (!open) return
            open = false
            inflateEnd(stream.ptr)
            nativeHeap.free(stream)
        }
    }

    actual override fun close() {
        input.use { file?.close() }
    }
}

/** What reads here says so itself. */
actual fun damage(e: IOException): String? = null
