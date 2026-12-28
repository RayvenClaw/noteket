package at.linuxio.noteket.data

import at.linuxio.noteket.phone.Digest
import at.linuxio.noteket.phone.Disk
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.Guard
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.Images
import at.linuxio.noteket.phone.InputStream
import at.linuxio.noteket.phone.Nowhere
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.Uri
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.input
import at.linuxio.noteket.phone.inside
import at.linuxio.noteket.phone.millis
import at.linuxio.noteket.phone.name
import at.linuxio.noteket.phone.output
import at.linuxio.noteket.phone.pour
import at.linuxio.noteket.phone.store
import at.linuxio.noteket.phone.weight
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

class NotReadable(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * The pictures and PDFs, in the app's own folder. A picture is written anew when it comes in: turned upright, at most
 * [LONGEST] pixels long, and without anything the camera has written into it, such as the place where it was taken.
 */
class Files(private val disk: Disk, val images: Images) {
    private val folder = File(disk.files, "files").apply { mkdirs() }
    private val small = File(disk.cache, "small").apply { mkdirs() }
    private val cache = Cache(24 * 1024 * 1024)

    fun file(name: String): File {
        require(isName(name)) { "not a name of ours: $name" }
        return File(folder, name)
    }

    /** Copies what the user has picked or photographed. The attachment is not saved anywhere yet. */
    suspend fun take(uri: Uri): Attachment = withContext(diskThreads) { if (images.isPdf(uri)) takePdf(uri) else takePicture(uri) }

    /** [take]s one after the other into [taken]. One that cannot be read does not keep the others out; what was wrong with it is thrown at the end. */
    suspend fun <T> each(some: List<T>, taken: MutableList<Attachment>, take: suspend (T) -> Attachment) {
        var trouble: IOException? = null
        for (one in some) try { taken += take(one) } catch (e: IOException) { trouble = trouble ?: e }
        trouble?.let { throw it }
    }

    private fun takePicture(uri: Uri): Attachment {
        val taken = images.take(uri, LONGEST)
        // the small one is made from the large one while that is at hand, so that no list has to wait for it
        return keep(taken.picture, taken.day).also { runCatching { loadSmall(it.file, THUMB) } }
    }

    /** Writes a picture as a file of its own. */
    fun keep(picture: Picture, taken: LocalDate? = null): Attachment {
        val name = "${Uuid.random()}.jpg"
        write(name) { out -> images.write(picture, 88, out) }
        return describe(name).copy(mime = "image/jpeg", day = taken)
    }

    private fun takePdf(uri: Uri): Attachment {
        val name = "${Uuid.random()}.pdf"
        disk.open(uri).use { from ->
            write(name) { out ->
                var size = 0L
                from.pour(out) { _, n ->
                    size += n
                    if (size > LARGEST) throw NotReadable("This file is larger than ${LARGEST / 1024 / 1024} MB.")
                }
            }
        }
        try {
            images.checkPdf(file(name))
        } catch (e: NotReadable) {
            file(name).delete()
            throw e
        }
        return describe(name).copy(mime = "application/pdf", name = runCatching { disk.called(uri) }.getOrDefault("").take(120))
    }

    /** A file appears under its name only once it is complete. */
    private fun write(name: String, content: (OutputStream) -> Unit) {
        val part = File(folder, "$name.part")
        try {
            part.store(content)
            if (!part.renameTo(file(name))) throw IOException("cannot write $name")
        } finally {
            part.delete()
        }
    }

    /** Takes a file out of a backup, if it is the one the backup says it is. */
    fun restore(name: String, sha256: String, input: InputStream) {
        val digest = Digest()
        write(name) { out ->
            var size = 0L
            input.pour(out) { bytes, n ->
                size += n
                if (size > LARGEST) throw IOException("$name is larger than anything this app has written")
                digest.update(bytes, 0, n)
            }
            if (sha256.isNotEmpty() && digest.done().hex() != sha256) throw IOException("$name is damaged")
        }
        forget(name)
    }

    private fun describe(name: String): Attachment {
        val file = file(name)
        return Attachment(file = name, size = file.length(), sha256 = file.sha256())
    }

    private fun forget(name: String) {
        cache.forget("$name@")
        for (longest in KEPT) kept(name, longest).delete()
    }

    /** What nothing refers to any more. Young files are left alone: an entry may be on its way, or a deletion be undone. */
    fun clean(used: Set<String>, olderThan: Long = 24 * 3600_000L) {
        val limit = millis() - olderThan
        folder.inside().filter { it.name !in used && it.lastModified() < limit }.forEach {
            it.delete()
            if (isName(it.name)) forget(it.name)
        }
        for (passing in listOf("camera", "share")) File(disk.cache, passing).inside().filter { it.lastModified() < limit }.forEach { it.delete() }
    }

    /** The picture, or the first page of the PDF, about [longest] pixels long. */
    suspend fun load(name: String, longest: Int): Picture? {
        val key = "$name@$longest"
        cache.get(key)?.let { return it }
        return withContext(diskThreads) {
            runCatching { if (longest in KEPT) loadSmall(name, longest) else images.read(file(name), longest) }.getOrNull()?.also { cache.put(key, it) }
        }
    }

    /** One that is there already, so that a list does not flicker. */
    fun ready(name: String, longest: Int): Picture? = cache.get("$name@$longest")

    private fun kept(name: String, longest: Int) = File(small, "$name.$longest.jpg")

    private fun loadSmall(name: String, longest: Int): Picture? {
        val kept = kept(name, longest)
        if (kept.length() > 0) runCatching { images.read(kept, longest) }.getOrNull()?.let { return it }
        val picture = images.read(file(name), longest) ?: return null
        runCatching {
            val part = File(small, "${Uuid.random()}.tmp")
            try {
                part.output().use { images.write(picture, 85, it) }
                part.renameTo(kept)
            } finally {
                part.delete()
            }
        }
        return picture
    }

    companion object {
        const val LONGEST = 2560
        /** As long as the small pictures in lists are. */
        const val THUMB = 320
        /** So long are those that are kept as files of their own beside the large one. */
        private val KEPT = listOf(THUMB, 640)
        const val LARGEST = 50L * 1024 * 1024
        private val NAME = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|pdf)")

        fun isName(name: String) = NAME.matches(name)

        /** The day a photo was taken, as its camera has written it down: "2024:05:17 10:11:12". */
        fun dayOf(exif: String): LocalDate? {
            val (y, m, d) = Regex("(\\d{4}):(\\d{2}):(\\d{2}).*").matchEntire(exif)?.destructured ?: return null
            return runCatching { LocalDate(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()?.takeIf { it.year in 1990..2200 }
        }
    }
}

/** The pictures that were seen last, up to so many bytes. One that would need most of the room is not kept: all the small ones in the lists would have to go for it. */
private class Cache(private val most: Int) {
    private val guard = Guard()
    private val all = LinkedHashMap<String, Picture>()
    private var size = 0L

    fun get(key: String): Picture? = guard.hold {
        // the one that was asked for last is the last to go
        all.remove(key)?.also { all[key] = it }
    }

    fun put(key: String, picture: Picture) = guard.hold {
        all.remove(key)?.let { size -= it.weight }
        if (picture.weight > most / 2) return@hold
        all[key] = picture
        size += picture.weight
        while (size > most) size -= all.remove(all.keys.first())!!.weight
    }

    fun forget(start: String) = guard.hold { for (key in all.keys.filter { it.startsWith(start) }) size -= all.remove(key)!!.weight }
}

private const val HEX = "0123456789abcdef"

fun ByteArray.hex() = buildString(size * 2) { for (b in this@hex) { append(HEX[b.toInt() shr 4 and 15]); append(HEX[b.toInt() and 15]) } }

fun File.sha256(): String {
    val digest = Digest()
    input().use { it.pour(Nowhere) { bytes, n -> digest.update(bytes, 0, n) } }
    return digest.done().hex()
}
