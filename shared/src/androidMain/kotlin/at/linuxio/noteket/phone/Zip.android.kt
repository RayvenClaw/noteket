package at.linuxio.noteket.phone

import java.io.EOFException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

actual class Zip actual constructor(out: OutputStream) : AutoCloseable {
    private val zip = ZipOutputStream(out)

    actual fun add(name: String, small: Boolean, content: (OutputStream) -> Unit) {
        zip.setLevel(if (small) Deflater.DEFAULT_COMPRESSION else Deflater.NO_COMPRESSION)
        zip.putNextEntry(ZipEntry(name))
        content(zip)
        zip.closeEntry()
    }

    actual override fun close() = zip.close()
}

actual class Unzip actual constructor(input: InputStream) : AutoCloseable {
    private val zip = ZipInputStream(input)
    actual fun next(): String? = zip.nextEntry?.name
    actual val content: InputStream get() = zip
    actual override fun close() = zip.close()
}

actual fun damage(e: IOException): String? = when (e) {
    is ZipException -> "The backup is damaged."
    is EOFException -> "The backup is not complete."
    else -> null
}
