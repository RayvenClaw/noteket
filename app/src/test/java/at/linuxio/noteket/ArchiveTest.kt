package at.linuxio.noteket

import at.linuxio.noteket.backup.*
import at.linuxio.noteket.data.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import at.linuxio.noteket.logic.of
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    private val key = Key.make("correct horse", rounds = 1000)
    private val noKey = { _: ByteArray, _: Int -> throw NeedsPassphrase() }
    private fun name(i: Int) = "%08x-0000-4000-8000-000000000000.jpg".format(i)
    private fun file(name: String) = File(folder.root, name)

    private fun library(files: Int = 3): Library {
        repeat(files) { file(name(it)).writeBytes(Random(it).nextBytes(1000 * (it + 1))) }
        return Library(
            pets = listOf(Pet(1, "Mimi", Species.CAT, birthday = LocalDate.of(2020, 2, 29), photo = name(0), weightMax = 5000.5)),
            entries = listOf(Entry(1, 1, Kind.WEIGHT, LocalDate.of(2026, 12, 25), LocalTime.of(8, 5), value = 4350.0, note = "Ünï “quotes” 🐈")),
            plans = listOf(Plan(1, 1, Kind.MEDICINE, "Tablet", due = LocalDate.of(2026, 12, 26), times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), before = listOf(0, 60))),
            foods = listOf(Food(1, "Crunchies", stock = 100.0, stockDay = LocalDate.of(2026, 12, 1), warn = null)), diets = listOf(Diet(1, 1, 1, 50.0, since = LocalDate.of(2026, 1, 1))),
            vets = listOf(Vet(1, "Dr. Huber", emergency = true)), attachments = (1 until files).map { Attachment(it.toLong(), Owner.ENTRY, 1, name(it), size = 1, sha256 = file(name(it)).sha256()) },
            questions = listOf(VetQuestion(1, 1, "Why?", noted = LocalDate.of(2026, 12, 1)), VetQuestion(2, 1, "How?", "So", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 25), 1)),
        )
    }

    private fun write(library: Library, key: Key? = null): ByteArray {
        val contents = Archive.contents(library, Settings(hue = 3), "2026-12-25T04:53", ::file, File::sha256)
        return ByteArrayOutputStream().also { Archive.write(it, contents, key, ::file) }.toByteArray()
    }

    @Test fun `what is written is read again, encrypted or not`() {
        val library = library()
        for (key in listOf(null, key)) {
            val seen = mutableMapOf<String, ByteArray>()
            val read = Archive.read(ByteArrayInputStream(write(library, key)), { _, _ -> key!! }) { packed, from -> seen[packed.name] = from.readBytes() }
            assertEquals(library, read.library)
            assertEquals(3, read.settings.hue)
            assertEquals(3, seen.size)
            for ((name, bytes) in seen) assertArrayEquals(file(name).readBytes(), bytes)
        }
    }

    @Test fun `only a backup with pictures of a food or a plan needs this version`() {
        val library = library()
        fun format(library: Library) = Archive.read(ByteArrayInputStream(write(library)), noKey).also { assertEquals(library, it.library) }.format
        // older versions read this one, and would hang a picture of food 1 on entry 1
        assertEquals(1, format(library))
        for (owner in listOf(Owner.PLAN, Owner.FOOD, Owner.VET, Owner.QUESTION)) assertEquals(2, format(library.copy(attachments = library.attachments.map { it.copy(owner = owner) })))
    }

    @Test fun `without a passphrase it is an ordinary ZIP file that can be read without the app`() {
        ZipInputStream(ByteArrayInputStream(write(library()))).use { zip ->
            assertEquals("noteket.json", zip.nextEntry!!.name)
            val text = zip.readBytes().decodeToString()
            assertTrue(text.contains("\"name\": \"Mimi\"") && text.contains("2026-12-25"))
        }
    }

    @Test fun `with a passphrase nothing in it can be read`() {
        val bytes = write(library(), key)
        val text = String(bytes, Charsets.ISO_8859_1)
        assertFalse(text.contains("Mimi") || text.contains("noteket.json"))
        assertThrows(NeedsPassphrase::class.java) { Archive.read(ByteArrayInputStream(bytes), noKey) }
        assertThrows(WrongPassphrase::class.java) { Archive.read(ByteArrayInputStream(bytes), { salt, rounds -> Key.make("wrong", salt, rounds) }) }
        // the salt and the rounds in the file are enough to get the key from the passphrase
        Archive.read(ByteArrayInputStream(bytes), { salt, rounds -> Key.make("correct horse", salt, rounds) })
    }

    @Test fun `the same library is never encrypted the same way twice`() {
        val library = library()
        assertFalse(write(library, key).contentEquals(write(library, key)))
    }

    @Test fun `every damage is noticed`() {
        val library = library()
        for (key in listOf(null, key)) {
            val good = write(library, key)
            val random = Random(1)
            // cut off at any place
            for (length in listOf(0, 5, 60, 100, good.size / 2, good.size - 30, good.size - 1)) {
                if (key == null && length == good.size - 1) continue // the last byte of a ZIP file is an empty comment
                if (key == null && length == good.size - 30) continue // and the end is a table of contents that is not needed
                assertThrows("cut to $length", IOException::class.java) { Archive.read(ByteArrayInputStream(good.copyOf(length)), { _, _ -> key!! }) }
            }
            if (key != null) repeat(200) {
                val bad = good.copyOf().also { bytes -> bytes[random.nextInt(bytes.size)] = (bytes[random.nextInt(bytes.size)] + 1 + random.nextInt(200)).toByte() }
                if (!bad.contentEquals(good)) assertThrows(IOException::class.java) { Archive.read(ByteArrayInputStream(bad), { salt, rounds -> if (salt.contentEquals(key.salt) && rounds == key.rounds) key else Key.make("correct horse", salt, 1) }) }
            }
        }
    }

    @Test fun `a changed picture is noticed`() {
        val library = library()
        val contents = Archive.contents(library, Settings(), "", ::file, File::sha256)
        file(name(1)).writeBytes(ByteArray(2000))
        val bytes = ByteArrayOutputStream().also { Archive.write(it, contents, null, ::file) }.toByteArray()
        assertThrows(BadBackup::class.java) { Archive.read(ByteArrayInputStream(bytes), noKey) }
    }

    @Test fun `a file that is lost already does not stop the backup, but is named`() {
        val library = library()
        file(name(2)).delete()
        val read = Archive.read(ByteArrayInputStream(write(library)), noKey)
        assertEquals(listOf(name(2)), read.lost)
        assertEquals(2, read.files.size)
    }

    @Test fun `a picture the phone has damaged does not stop the backup`() {
        val library = library()
        file(name(1)).writeBytes(ByteArray(10))
        val read = Archive.read(ByteArrayInputStream(write(library)), noKey) { packed, from -> if (packed.name == name(1)) assertEquals(10, from.readBytes().size) }
        assertEquals(library, read.library)
    }

    @Test fun `currency and units come along to a phone from another country`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("de-AT"))
            // also if nobody has ever changed a setting
            val contents = Archive.contents(library(), Settings(), "", ::file, File::sha256)
            val bytes = ByteArrayOutputStream().also { Archive.write(it, contents, null, ::file) }.toByteArray()
            Locale.setDefault(Locale.US)
            val read = Archive.read(ByteArrayInputStream(bytes), noKey).settings
            assertEquals("EUR" to false, read.currency to read.imperial)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun `pieces of every length`() {
        for (length in listOf(0, 1, 65535, 65536, 65537, 131072, 200_000)) {
            val plain = Random(length).nextBytes(length)
            val out = ByteArrayOutputStream()
            Encrypting(out, key).use { it.write(plain) }
            assertArrayEquals("$length", plain, Decrypting(ByteArrayInputStream(out.toByteArray())) { _, _ -> key }.readBytes())
            // a whole piece cut off at the end
            if (length > 65536) assertThrows(WrongPassphrase::class.java) { Decrypting(ByteArrayInputStream(out.toByteArray().copyOf(60 + 65536 + 16))) { _, _ -> key }.readBytes() }
        }
    }

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> for ((name, text) in entries) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() } }
    }.toByteArray()

    @Test fun `other files are refused with a word that helps`() {
        fun message(bytes: ByteArray) = assertThrows(BadBackup::class.java) { Archive.read(ByteArrayInputStream(bytes), noKey) }.message!!
        assertTrue(message(zip("photo.jpg" to "x")).contains("not a backup"))
        assertTrue(message("Hello".toByteArray()).contains("not a backup"))
        assertTrue(message(zip("noteket.json" to "{\"app\":\"other\"}")).contains("not a backup"))
        assertTrue(message(zip("noteket.json" to "{\"format\":99}")).contains("newer version"))
        assertTrue(message(zip("noteket.json" to "{\"library\":{\"pets\":[{\"birthday\":\"yesterday\"}]}}")).contains("damaged"))
        assertTrue(message(zip("noteket.json" to "nonsense")).contains("damaged"))
    }

    @Test fun `no file gets out of its folder`() {
        val index = "{\"files\":[{\"name\":\"../../evil.jpg\",\"size\":1,\"sha256\":\"\"}]}"
        var written = false
        assertThrows(BadBackup::class.java) { Archive.read(ByteArrayInputStream(zip("noteket.json" to index, "files/../../evil.jpg" to "x")), noKey) { _, _ -> written = true } }
        assertFalse(written)
    }

    @Test fun `a backup of an older version, which lacks fields, and one with more of them`() {
        val read = Archive.read(ByteArrayInputStream(zip("noteket.json" to "{\"library\":{\"pets\":[{\"id\":1,\"name\":\"Rex\",\"species\":\"DRAGON\",\"wings\":2}]},\"new\":true}")), noKey)
        // a species this version does not know becomes the usual one, and the pet is still there
        assertEquals("Rex", read.library.pets.single().name)
    }

    @Test fun `backups of version 0_5 are read, encrypted or not`() {
        // written by that version itself; the tests of the iPhone read the same files
        for (name in listOf("old.zip", "old.noteket")) {
            var bytes = 0
            val read = File("../shared/fixtures/$name").inputStream().use { input ->
                Archive.read(input, { salt, rounds -> Key.make("correct horse 🐈", salt, rounds) }) { packed, from -> bytes += from.readBytes().size.also { assertEquals(packed.size, it.toLong()) } }
            }
            assertEquals(listOf("Mimi", "Rex"), read.library.pets.map { it.name }.take(2))
            assertEquals(3 to 55_403, read.files.size to bytes)
            assertEquals(Triple("EUR", 3, LocalTime.of(7, 45)), read.settings.run { Triple(currency, hue, remindAt) })
            assertEquals(null, Archive.flaw(read.library))
        }
    }
}
