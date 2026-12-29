@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package at.linuxio.noteket

import androidx.sqlite.driver.NativeSQLiteDriver
import androidx.sqlite.execSQL
import at.linuxio.noteket.backup.Archive
import at.linuxio.noteket.backup.BadBackup
import at.linuxio.noteket.backup.Key
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.Db
import at.linuxio.noteket.data.Entry
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.Vet
import at.linuxio.noteket.data.VetQuestion
import at.linuxio.noteket.data.hex
import at.linuxio.noteket.data.open
import at.linuxio.noteket.data.sha256
import at.linuxio.noteket.data.whole
import at.linuxio.noteket.logic.money
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.phone.Disk
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.IosImages
import at.linuxio.noteket.phone.Locale
import at.linuxio.noteket.phone.Uri
import at.linuxio.noteket.phone.currencyDigits
import at.linuxio.noteket.phone.file
import at.linuxio.noteket.phone.high
import at.linuxio.noteket.phone.hmac
import at.linuxio.noteket.phone.input
import at.linuxio.noteket.phone.most
import at.linuxio.noteket.phone.output
import at.linuxio.noteket.phone.path
import at.linuxio.noteket.phone.store
import at.linuxio.noteket.phone.stretch
import at.linuxio.noteket.phone.uri
import at.linuxio.noteket.phone.wide
import at.linuxio.noteket.phone.write
import at.linuxio.noteket.report.Part
import at.linuxio.noteket.report.writeReport
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.Foundation.NSLocale
import platform.Foundation.NSTemporaryDirectory
import platform.posix.getenv

/** What an iPhone does in its own way, in the simulator. Encryption needs Swift: ios/NoteketTests. */
class PhoneTest {
    private val folder = File(File(NSTemporaryDirectory()), Uuid.random().toString()).apply { mkdirs() }
    private val fixtures = File(assertNotNull(getenv("FIXTURES")).toKString())
    private val noKey = { _: ByteArray, _: Int -> error("this is not encrypted") }

    private val disk = object : Disk {
        override val files = folder
        override val cache = folder
        override fun free() = Long.MAX_VALUE
        override fun open(uri: Uri) = uri.file()!!.input()
        override fun called(uri: Uri) = "x"
    }
    private val files = Files(disk, IosImages())

    @AfterTest fun clear() { folder.delete() }

    @Test fun cryptographyIsThatOfEverybody() {
        val all = File(folder, "abc").apply { store { it.write("abc".encodeToByteArray()) } }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", all.sha256())
        // RFC 4231, the second one, and the well-known one of PBKDF2 with SHA-256
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", hmac("Jefe".encodeToByteArray(), "what do ya want for nothing?".encodeToByteArray()).hex())
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43", stretch("password", "salt".encodeToByteArray(), 2, 32).hex())
    }

    @Test fun aBackupOfAnAndroidPhoneIsRead() {
        var bytes = 0
        val read = File(fixtures, "old.zip").input().use { Archive.read(it, noKey) { _, from -> bytes += from.most(Int.MAX_VALUE).size } }
        assertEquals(listOf("Mimi", "Rex"), read.library.pets.map { it.name }.take(2))
        assertEquals(3 to 55_403, read.files.size to bytes)
        assertEquals(LocalTime(7, 45), read.settings.remindAt)
    }

    @Test fun whatIsWrittenIsReadAgainAndDamageIsNoticed() {
        val old = File(fixtures, "old.zip").input().use { Archive.read(it, noKey) { packed, from -> files.restore(packed.name, packed.sha256, from) } }
        val file = File(folder, "new.zip")
        Archive.write(file.output(), Archive.contents(old.library, old.settings, "", files::file, File::sha256), null, files::file)
        val read = file.input().use { Archive.read(it, noKey) }
        assertEquals(old.library, read.library)
        assertEquals(old.files, read.files)
        val bytes = file.input().use { it.most(Int.MAX_VALUE) }
        File(folder, "bad.zip").store { it.write(bytes.copyOf(bytes.size / 2)) }
        assertFailsWith<BadBackup> { File(folder, "bad.zip").input().use { Archive.read(it, noKey) } }
    }

    @Test fun theDatabaseKeepsAllOrNothing() = runBlocking {
        val db = Db.open(folder)
        try {
            val library = File(fixtures, "old.zip").input().use { Archive.read(it, noKey) }.library
            db.whole { db.tables().replace(library) }
            val before = db.tables().library()
            assertEquals(library.pets.toSet(), before.pets.toSet())
            assertEquals(library.entries.toSet(), before.entries.toSet())
            assertEquals(library.plans.toSet(), before.plans.toSet())
            assertFailsWith<IllegalStateException> {
                db.whole {
                    db.tables().put(Pet(name = "half"))
                    error("in the middle")
                }
            }
            assertEquals(before, db.tables().library())
        } finally {
            db.close()
        }
    }

    @Test fun whatAnOlderVersionHasWrittenIsStillThere() = runBlocking {
        val made = Json.parseToJsonElement(File(fixtures, "../schemas/at.linuxio.noteket.data.Db/1.json").input().use { it.most(Int.MAX_VALUE) }.decodeToString())
            .jsonObject.getValue("database").jsonObject
        val old = NativeSQLiteDriver().open(File(folder, Db.NAME).path)
        try {
            for (table in made.getValue("entities").jsonArray.map { it.jsonObject }) {
                fun run(it: JsonObject) = old.execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table.getValue("tableName").jsonPrimitive.content))
                run(table)
                table["indices"]?.jsonArray?.forEach { run(it.jsonObject) }
            }
            made.getValue("setupQueries").jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            old.execSQL("INSERT INTO vet (id, name, role, phone, email, address, hours, note, emergency) VALUES (4, 'Dr. Huber', '', '', '', '', '', '', 1)")
            old.execSQL("PRAGMA user_version = 1")
        } finally {
            old.close()
        }
        val new = Db.open(folder)
        try {
            assertEquals(Library(vets = listOf(Vet(4, "Dr. Huber", emergency = true))), new.tables().library())
            new.tables().put(VetQuestion(petId = 1, text = "Why?", noted = LocalDate(2026, 12, 29)))
            assertEquals("Why?", new.tables().questions().single().text)
        } finally {
            new.close()
        }
    }

    @Test fun picturesComeInSmallAndPdfsAreRead() = runBlocking {
        val library = File(fixtures, "old.zip").input().use { Archive.read(it, noKey) { packed, from -> files.restore(packed.name, packed.sha256, from) } }.library
        val photo = library.pets.first().photo!!
        val taken: Attachment = files.take(files.file(photo).uri())
        assertEquals(files.file(taken.file).length(), taken.size)
        val small = assertNotNull(files.load(taken.file, 320))
        assertEquals(320, maxOf(small.wide, small.high))
        assertEquals(small.wide to small.high, small.seen.width to small.seen.height)

        val pdf = File(folder, "report.pdf")
        pdf.output().use { writeReport(it, library, library.pets.first(), Part.entries.toSet(), null, LocalDate(2026, 12, 25), Settings(currency = "EUR", imperial = false), small) }
        val paper = files.take(pdf.uri())
        assertEquals("application/pdf", paper.mime)
        assertTrue(files.images.pdfPages(files.file(paper.file)) in 1..4)
        assertEquals(1000, assertNotNull(files.images.pdfPage(files.file(paper.file), 0, 1000)).high)
        assertNull(files.images.pdfPage(files.file(paper.file), 99, 1000))
    }

    @Test fun veryLongTextsEndSomewhere() {
        val pet = Pet(1, "Very ".repeat(60), habits = "word ".repeat(6000), allergies = "everything ".repeat(60))
        val library = Library(pets = listOf(pet), entries = (1L..200L).map { Entry(it, 1, Kind.VET, LocalDate(2020, 1, 1), title = "x", note = if (it == 7L) "long ".repeat(9000) else "short") })
        val pdf = File(folder, "long.pdf")
        pdf.output().use { writeReport(it, library, pet, Part.entries.toSet(), null, LocalDate(2026, 12, 25), Settings(currency = "EUR", imperial = false), null) }
        assertTrue(files.images.pdfPages(pdf) in 5..80)
    }

    @Test fun numbersAreThoseOfTheCountry() {
        val austria = Locale(NSLocale("de_AT"))
        val america = Locale(NSLocale("en_US"))
        assertEquals("4,35", number(4.345, 2, austria))
        assertEquals("4.35", number(4.345, 2, america))
        assertEquals("5", number(5.0, 2, america))
        assertEquals("1,250.50 €", money(125050, "EUR", america))
        assertEquals(listOf(2, 0, 3, null), listOf("EUR", "JPY", "KWD", "XQQ").map(::currencyDigits))
        assertEquals("leon strasse", plain("León Straße"))
    }

    @Test fun aKeyIsTheSameEverywhere() = assertEquals(52, Key.unpack(Key.make("x", rounds = 1).pack()).pack().size)
}
