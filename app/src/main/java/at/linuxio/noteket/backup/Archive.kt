package at.linuxio.noteket.backup

import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.hex
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// A backup is an ordinary ZIP file: noteket.json with everything that was typed, readable without this app, and the
// pictures and PDFs in files/.

@Serializable
data class Packed(val name: String, val size: Long, val sha256: String)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Contents(
    @EncodeDefault val app: String = "noteket",
    /** Of this format. A newer one than [Archive.FORMAT] cannot be read. */
    @EncodeDefault val format: Int = Archive.FORMAT,
    val made: String = "",
    val library: Library = Library(),
    @EncodeDefault val settings: Settings = Settings(),
    val files: List<Packed> = emptyList(),
    /** Files that were missing on the phone already when the backup was made. */
    val lost: List<String> = emptyList(),
)

class BadBackup(message: String, cause: Throwable? = null) : IOException(message, cause)

object Archive {
    const val FORMAT = 1
    private const val INDEX = "noteket.json"
    private const val LARGEST_INDEX = 64 * 1024 * 1024

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = " "
        ignoreUnknownKeys = true
        encodeDefaults = false
        coerceInputValues = true
    }

    /** Lists the files of a library with what they must be; [file] says where each one is. */
    fun contents(library: Library, settings: Settings, made: String, file: (String) -> File, sum: (File) -> String): Contents {
        // As the files are now, not as they should be: one that the phone has damaged must not stop all backups.
        val (there, lost) = library.fileNames().sorted().partition { file(it).isFile }
        return Contents(
            made = made,
            library = library,
            settings = settings.copy(backupFolder = null),
            files = there.map { Packed(it, file(it).length(), sum(file(it))) },
            lost = lost,
        )
    }

    fun write(out: OutputStream, contents: Contents, key: Key?, file: (String) -> File, progress: (Float) -> Unit = {}) {
        // closing the ZIP file must close the encryption, which writes its last piece then
        val inner = if (key != null) Encrypting(out, key) else out
        ZipOutputStream(inner.buffered(64 * 1024)).use { zip ->
            zip.putNextEntry(ZipEntry(INDEX))
            zip.write(json.encodeToString(contents).toByteArray())
            zip.closeEntry()
            // pictures are compressed already
            zip.setLevel(Deflater.NO_COMPRESSION)
            val total = contents.files.sumOf { it.size }.coerceAtLeast(1)
            var done = 0L
            for (packed in contents.files) {
                zip.putNextEntry(ZipEntry("files/${packed.name}"))
                file(packed.name).inputStream().use { it.copyTo(zip, 64 * 1024) }
                zip.closeEntry()
                done += packed.size
                progress(done.toFloat() / total)
            }
        }
    }

    /**
     * Reads a backup from its beginning to its end and compares every file with the checksum the index has. [file] gets
     * each of them and has to read all of it. Whoever returns from here has a whole and undamaged backup.
     */
    fun read(
        input: InputStream,
        key: (salt: ByteArray, rounds: Int) -> Key,
        progress: (Float) -> Unit = {},
        begin: (Contents) -> Unit = {},
        file: (Packed, InputStream) -> Unit = { _, from -> from.copyTo(Nowhere) },
    ): Contents {
        val start = BufferedInputStream(input, 64 * 1024)
        start.mark(Decrypting.START)
        val magic = start.readNBytesCompat(Decrypting.START)
        start.reset()
        val plain = if (Decrypting.isEncrypted(magic)) Decrypting(start, key) else start
        try {
            ZipInputStream(plain).use { zip ->
                val first = zip.nextEntry
                if (first?.name != INDEX) throw BadBackup("This is not a backup of noteket.")
                // a small file can unpack to more than any phone has
                val index = zip.readNBytesCompat(LARGEST_INDEX + 1)
                if (index.size > LARGEST_INDEX) throw BadBackup("The backup is damaged: its index is far too large.")
                val contents = json.decodeFromString<Contents>(index.decodeToString())
                if (contents.app != "noteket") throw BadBackup("This is not a backup of noteket.")
                if (contents.format > FORMAT) throw BadBackup("This backup was made by a newer version of noteket. Update the app first.")
                begin(contents)
                val missing = contents.files.associateByTo(LinkedHashMap()) { it.name }
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.removePrefix("files/")
                    // only names of our own, so that nothing can be written anywhere else
                    if (!entry.name.startsWith("files/") || !Files.isName(name)) continue
                    val packed = missing.remove(name) ?: continue
                    val counted = Counted(zip)
                    file(packed, counted)
                    if (counted.sum() != packed.sha256) throw BadBackup("The backup is damaged: $name is not what it was.")
                    progress(1 - missing.size.toFloat() / contents.files.size)
                }
                if (missing.isNotEmpty()) throw BadBackup("The backup is not complete: ${missing.size} of its files are missing.")
                // to the very end, so that an encrypted file is known to be whole
                plain.copyTo(Nowhere)
                return contents
            }
        } catch (e: ZipException) {
            throw BadBackup("The backup is damaged.", e)
        } catch (e: java.io.EOFException) {
            throw BadBackup("The backup is not complete.", e)
        } catch (e: SerializationException) {
            throw BadBackup("The backup is damaged.", e)
        } catch (e: java.time.DateTimeException) {
            throw BadBackup("The backup is damaged.", e)
        } catch (e: IllegalArgumentException) {
            throw BadBackup("The backup is damaged.", e)
        }
    }

    /**
     * What this app would never have written. A backup may come from anywhere, and nothing in it may name a file outside of
     * the app's folder, or hold a number or a day that makes the app stumble each time it is opened. Asked only before
     * something is restored: whatever strange things somebody has typed, making a backup of them must not fail.
     */
    fun flaw(library: Library): String? {
        val days = library.run {
            pets.flatMap { listOf(it.birthday, it.adopted, it.died) } + entries.flatMap { listOf(it.date, it.until) } + plans.flatMap { listOf(it.due, it.anchor, it.last) } +
                diets.flatMap { listOf(it.since, it.until) } + foods.map { it.stockDay } + attachments.map { it.day }
        }
        val numbers = library.run {
            pets.flatMap { listOf(it.weightMin, it.weightMax) } + entries.map { it.value } + plans.flatMap { listOf(it.stock, it.perDose) } + foods.flatMap { listOf(it.kcal, it.pack, it.stock) } + diets.map { it.perDay }
        }
        return when {
            library.fileNames().any { !Files.isName(it) } -> "it names a file that is none of this app's"
            days.any { it != null && it.year !in 1800..9999 } -> "it has an impossible day"
            numbers.any { it != null && (!it.isFinite() || it < 0 || it > 1e12) } -> "it has an impossible number"
            library.plans.any { it.every !in 0..999 || it.before.size > 100 || it.times.size > 1440 || it.before.any { m -> m !in 0..525_600 } } -> "it has an impossible plan"
            library.foods.any { (it.warn ?: 0) !in 0..365 } -> "it has an impossible food"
            library.entries.any { (it.score ?: 1) !in 1..if (it.kind == Kind.WEIGHT) 9 else 3 } -> "it has an impossible entry"
            else -> null
        }
    }

    fun isEncrypted(input: InputStream): Boolean = Decrypting.isEncrypted(input.readNBytesCompat(Decrypting.START))

    /** Sums up what is read from it, and does not close what it reads from. */
    private class Counted(private val from: InputStream) : InputStream() {
        private val digest = MessageDigest.getInstance("SHA-256")
        override fun read(): Int = from.read().also { if (it >= 0) digest.update(it.toByte()) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = from.read(b, off, len).also { if (it > 0) digest.update(b, off, it) }
        fun sum(): String {
            copyTo(Nowhere)
            return digest.digest().hex()
        }
    }

    private object Nowhere : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }
}

/** Counts what is written through it. */
class Counting(out: OutputStream) : FilterOutputStream(out) {
    var size = 0L
        private set

    override fun write(b: Int) {
        out.write(b)
        size++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        size += len
    }
}
