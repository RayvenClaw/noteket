package at.linuxio.noteket.backup

import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.hex
import at.linuxio.noteket.phone.Digest
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.InputStream
import at.linuxio.noteket.phone.Joined
import at.linuxio.noteket.phone.Nowhere
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Unzip
import at.linuxio.noteket.phone.Zip
import at.linuxio.noteket.phone.buffered
import at.linuxio.noteket.phone.damage
import at.linuxio.noteket.phone.input
import at.linuxio.noteket.phone.isFile
import at.linuxio.noteket.phone.most
import at.linuxio.noteket.phone.pour
import at.linuxio.noteket.phone.write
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
    const val FORMAT = 2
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
            format = library.format,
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
        Zip(inner.buffered()).use { zip ->
            zip.add(INDEX, small = true) { it.write(json.encodeToString(contents).encodeToByteArray()) }
            val total = contents.files.sumOf { it.size }.coerceAtLeast(1)
            var done = 0L
            for (packed in contents.files) {
                // pictures are compressed already
                zip.add("files/${packed.name}", small = false) { to -> file(packed.name).input().use { it.pour(to) } }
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
        file: (Packed, InputStream) -> Unit = { _, from -> from.pour(Nowhere) },
    ): Contents {
        val magic = input.most(Decrypting.START)
        val start = Joined(magic, input).buffered()
        val plain = if (Decrypting.isEncrypted(magic)) Decrypting(start, key) else start
        try {
            Unzip(plain).use { zip ->
                if (zip.next() != INDEX) throw BadBackup("This is not a backup of noteket.")
                // a small file can unpack to more than any phone has
                val index = zip.content.most(LARGEST_INDEX + 1)
                if (index.size > LARGEST_INDEX) throw BadBackup("The backup is damaged: its index is far too large.")
                val contents = json.decodeFromString<Contents>(index.decodeToString())
                if (contents.app != "noteket") throw BadBackup("This is not a backup of noteket.")
                if (contents.format > FORMAT) throw BadBackup("This backup was made by a newer version of noteket. Update the app first.")
                begin(contents)
                val missing = contents.files.associateByTo(LinkedHashMap()) { it.name }
                while (true) {
                    val path = zip.next() ?: break
                    val name = path.removePrefix("files/")
                    // only names of our own, so that nothing can be written anywhere else
                    if (!path.startsWith("files/") || !Files.isName(name)) continue
                    val packed = missing.remove(name) ?: continue
                    val counted = Counted(zip.content)
                    file(packed, counted)
                    if (counted.sum() != packed.sha256) throw BadBackup("The backup is damaged: $name is not what it was.")
                    progress(1 - missing.size.toFloat() / contents.files.size)
                }
                if (missing.isNotEmpty()) throw BadBackup("The backup is not complete: ${missing.size} of its files are missing.")
                // to the very end, so that an encrypted file is known to be whole
                plain.pour(Nowhere)
                return contents
            }
        } catch (e: IOException) {
            throw BadBackup(damage(e) ?: throw e, e)
        } catch (e: SerializationException) {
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
                diets.flatMap { listOf(it.since, it.until) } + foods.map { it.stockDay } + attachments.map { it.day } + questions.flatMap { listOf(it.noted, it.answered) }
        }
        val numbers = library.run {
            pets.flatMap { listOf(it.weightMin, it.weightMax) } + entries.map { it.value } + plans.flatMap { listOf(it.stock, it.perDose) } + foods.flatMap { listOf(it.kcal, it.pack, it.stock) } + diets.map { it.perDay }
        }
        return when {
            library.fileNames().any { !Files.isName(it) } -> "it names a file that is none of this app's"
            days.any { it != null && it.year !in 1000..9999 } -> "it has an impossible day"
            numbers.any { it != null && (!it.isFinite() || it < 0 || it > 1e12) } -> "it has an impossible number"
            library.plans.any { it.every !in 0..999 || it.before.size > 100 || it.times.size > 1440 || it.before.any { m -> m !in 0..525_600 } } -> "it has an impossible plan"
            library.foods.any { (it.warn ?: 0) !in 0..365 } -> "it has an impossible food"
            library.entries.any { (it.score ?: 1) !in 1..if (it.kind == Kind.WEIGHT) 9 else 3 } -> "it has an impossible entry"
            else -> null
        }
    }

    fun isEncrypted(input: InputStream): Boolean = Decrypting.isEncrypted(input.most(Decrypting.START))

    /** Sums up what is read from it, and does not close what it reads from. */
    private class Counted(private val from: InputStream) : InputStream() {
        private val digest = Digest()
        override fun read(): Int = from.read().also { if (it >= 0) digest.update(byteArrayOf(it.toByte()), 0, 1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = from.read(b, off, len).also { if (it > 0) digest.update(b, off, it) }
        fun sum(): String {
            pour(Nowhere)
            return digest.done().hex()
        }
    }
}

/** Counts what is written through it. */
class Counting(private val out: OutputStream) : OutputStream() {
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

    override fun flush() = out.flush()
    override fun close() = out.close()
}
