package at.linuxio.noteket.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NotReadable(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * The pictures and PDFs, in the app's own folder. A picture is written anew when it comes in: turned upright, at most
 * [LONGEST] pixels long, and without anything the camera has written into it, such as the place where it was taken.
 */
class Files(private val context: Context) {
    private val folder = File(context.filesDir, "files").apply { mkdirs() }
    private val small = File(context.cacheDir, "small").apply { mkdirs() }
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    fun file(name: String): File {
        require(isName(name)) { "not a name of ours: $name" }
        return File(folder, name)
    }

    /** Copies what the user has picked or photographed. The attachment is not saved anywhere yet. */
    suspend fun take(uri: Uri): Attachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        try {
            if (mime == "application/pdf") takePdf(uri) else takePicture(uri)
        } catch (e: NotReadable) {
            throw e
        } catch (e: java.io.FileNotFoundException) {
            Log.w("noteket", "cannot open $mime", e)
            throw NotReadable("This file cannot be opened. Is it still there?", e)
        } catch (e: Exception) {
            Log.w("noteket", "cannot take $mime", e)
            throw NotReadable("This file cannot be read as a picture or a PDF.", e)
        } catch (e: OutOfMemoryError) {
            throw NotReadable("This picture is too large.", e)
        }
    }

    private fun takePicture(uri: Uri): Attachment {
        val taken = runCatching { context.contentResolver.openInputStream(uri)?.use(::dayOf) }.getOrNull()
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > LONGEST) {
                val scale = LONGEST.toDouble() / longest
                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        }
        // the small one is made from the large one while that is at hand, so that no list has to wait for it
        return keep(picture, taken).also { runCatching { loadSmall(it.file, THUMB) } }
    }

    /** Writes a picture as a file of its own. */
    fun keep(picture: Bitmap, taken: LocalDate? = null): Attachment {
        val opaque = if (!picture.hasAlpha()) picture else createBitmap(picture.width, picture.height).also {
            android.graphics.Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(picture, 0f, 0f, null) }
        }
        val name = "${UUID.randomUUID()}.jpg"
        write(name) { out -> if (!opaque.compress(Bitmap.CompressFormat.JPEG, 88, out)) throw IOException("cannot write the picture") }
        return describe(name).copy(mime = "image/jpeg", day = taken)
    }

    private fun takePdf(uri: Uri): Attachment {
        val name = "${UUID.randomUUID()}.pdf"
        val input = context.contentResolver.openInputStream(uri) ?: throw NotReadable("This file cannot be opened.")
        input.use { from ->
            write(name) { out ->
                val buffer = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > LARGEST) throw NotReadable("This file is larger than ${LARGEST / 1024 / 1024} MB.")
                    out.write(buffer, 0, n)
                }
            }
        }
        try {
            ParcelFileDescriptor.open(file(name), ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { pdf -> require(pdf.pageCount > 0) } }
        } catch (e: SecurityException) {
            file(name).delete()
            throw NotReadable("This PDF is protected with a password.", e)
        } catch (e: Exception) {
            file(name).delete()
            throw NotReadable("This PDF is damaged.", e)
        }
        return describe(name).copy(mime = "application/pdf", name = called(uri))
    }

    private fun called(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull().orEmpty().take(120)

    /** A file appears under its name only once it is complete. */
    private fun write(name: String, content: (java.io.OutputStream) -> Unit) {
        val part = File(folder, "$name.part")
        try {
            part.outputStream().use { out ->
                content(out)
                out.fd.sync()
            }
            if (!part.renameTo(file(name))) throw IOException("cannot write $name")
        } finally {
            part.delete()
        }
    }

    /** Takes a file out of a backup, if it is the one the backup says it is. */
    fun restore(name: String, sha256: String, input: InputStream) {
        val digest = MessageDigest.getInstance("SHA-256")
        write(name) { out ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                size += n
                if (size > LARGEST) throw IOException("$name is larger than anything this app has written")
                digest.update(buffer, 0, n)
                out.write(buffer, 0, n)
            }
            if (sha256.isNotEmpty() && digest.digest().hex() != sha256) throw IOException("$name is damaged")
        }
        forget(name)
    }

    private fun describe(name: String): Attachment {
        val file = file(name)
        return Attachment(file = name, size = file.length(), sha256 = file.sha256())
    }

    private fun forget(name: String) {
        cache.snapshot().keys.filter { it.startsWith("$name@") }.forEach(cache::remove)
        small.listFiles { it: File -> it.name.startsWith(name) }?.forEach(File::delete)
    }

    /** What nothing refers to any more. Young files are left alone: an entry may be on its way, or a deletion be undone. */
    fun clean(used: Set<String>, olderThan: Long = 24 * 3600_000L) {
        val limit = System.currentTimeMillis() - olderThan
        folder.listFiles()?.filter { it.name !in used && it.lastModified() < limit }?.forEach {
            it.delete()
            if (isName(it.name)) forget(it.name)
        }
        File(context.cacheDir, "camera").listFiles()?.filter { it.lastModified() < limit }?.forEach(File::delete)
        File(context.cacheDir, "share").listFiles()?.filter { it.lastModified() < limit }?.forEach(File::delete)
    }

    /** The picture, or the first page of the PDF, about [longest] pixels long. */
    suspend fun load(name: String, longest: Int): Bitmap? {
        val key = "$name@$longest"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { if (longest <= SMALL) loadSmall(name, longest) else decode(file(name), longest) }.getOrNull()?.also {
                // on its way to the graphics memory now, not when it has to be drawn
                it.prepareToDraw()
                cache.put(key, it)
            }
        }
    }

    /** One that is there already, so that a list does not flicker. */
    fun ready(name: String, longest: Int): Bitmap? = cache.get("$name@$longest")

    private fun loadSmall(name: String, longest: Int): Bitmap? {
        val kept = File(small, "$name.$longest.jpg")
        if (kept.length() > 0) BitmapFactory.decodeFile(kept.path)?.let { return it }
        val picture = decode(file(name), longest) ?: return null
        runCatching {
            val part = File.createTempFile("small", null, small)
            part.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            part.renameTo(kept)
        }
        return picture
    }

    private fun decode(file: File, longest: Int): Bitmap? {
        if (file.name.endsWith(".pdf")) return pdfPage(file, 0, longest)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        val have = max(size.outWidth, size.outHeight)
        if (have <= 0) return null
        var sample = 1
        while (have / (sample * 2) >= longest) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    companion object {
        const val LONGEST = 2560
        const val SMALL = 640
        /** As long as the small pictures in lists are. */
        const val THUMB = 320
        const val LARGEST = 50L * 1024 * 1024
        private val NAME = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|pdf)")

        fun isName(name: String) = NAME.matches(name)

        fun pdfPage(file: File, page: Int, longest: Int): Bitmap? =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { pdf ->
                    if (page >= pdf.pageCount) return null
                    pdf.openPage(page).use {
                        val scale = longest.toFloat() / max(it.width, it.height)
                        val picture = createBitmap((it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1))
                        picture.eraseColor(Color.WHITE)
                        it.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        picture
                    }
                }
            }

        fun pdfPages(file: File): Int = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { pdf -> pdf.pageCount } }
        }.getOrDefault(0)

        /** The day a photo was taken, as its camera has written it down. */
        fun dayOf(input: InputStream): LocalDate? {
            val text = ExifInterface(input).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: return null
            val day = Regex("(\\d{4}):(\\d{2}):(\\d{2}).*").matchEntire(text)?.destructured ?: return null
            val (y, m, d) = day
            return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()?.takeIf { it.year in 1990..2200 }
        }
    }
}

fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().hex()
}
