package at.linuxio.noteket

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.backup.*
import at.linuxio.noteket.data.Owner
import at.linuxio.noteket.data.VetQuestion
import at.linuxio.noteket.data.*
import at.linuxio.noteket.ui.cut
import java.io.File
import java.io.IOException
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.plusYears
import at.linuxio.noteket.logic.minusHours
import at.linuxio.noteket.logic.plusHours
import at.linuxio.noteket.logic.dayAfter
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.turn
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowStatFs

/** The database, the files and the backups as they work together on a phone. */
@RunWith(AndroidJUnit4::class)
class PhoneTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: Db
    private lateinit var store: Store
    private lateinit var files: Files
    private lateinit var repo: Repo
    private lateinit var backup: Backup
    private lateinit var place: File
    private val now = LocalDateTime.of(2026, 12, 25, 12, 0)
    private val today = now.toLocalDate()

    /** Without the phone's key store, which there is none of here. */
    private object OpenVault : Vault {
        override fun seal(key: Key) = key.pack().hex()
        override fun open(sealed: String) = Key.unpack(sealed.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }

    @Before fun start() {
        ShadowStatFs.registerStats(context.filesDir, 1_000_000, 900_000, 900_000)
        db = Room.inMemoryDatabaseBuilder(context, Db::class.java).allowMainThreadQueries().build()
        store = Store(context)
        store.memory { Memory() }
        store.settings { Settings(currency = "EUR", imperial = false) }
        files = Files(context)
        repo = Repo(db, files, store, Trash(context))
        place = folder.newFolder("backups")
        backup = Backup(context, repo, files, store, OpenVault, "7f3a") { Plain(if (it == null) place else File(it)) }
    }

    @After fun stop() = db.close()

    private suspend fun pet(name: String = "Mimi") = repo.save(Pet(name = name, species = Species.CAT))

    private fun picture(name: String = "photo.jpg", wide: Int = 400, high: Int = 300, exif: (ExifInterface) -> Unit = {}): Uri {
        val file = File(folder.root, name)
        val bitmap = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED); for (x in 0 until wide / 2) for (y in 0 until high / 2) setPixel(x, y, Color.BLUE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.path).apply(exif).saveAttributes()
        return Uri.fromFile(file)
    }

    // ---- changing things ----

    @Test fun `a pet with everything survives the database`() = runBlocking {
        val pet = Pet(name = "Mimi", species = Species.OTHER, speciesName = "Lynx", sex = Sex.FEMALE, birthday = LocalDate.of(2020, 2, 29), weightMin = 3500.5, size = Size.GIANT, hue = 4, photo = "x")
        val id = repo.save(pet)
        assertEquals(pet.copy(id = id, position = 1), repo.now().pet(id))
        repo.save(repo.now().pet(id)!!.copy(name = "Lynxi"))
        assertEquals(listOf("Lynxi"), repo.now().pets.map { it.name })
    }

    @Test fun `ticking off makes an entry, goes on, and can be taken back`() = runBlocking {
        val pet = pet()
        val id = repo.save(Plan(kind = Kind.MEDICINE, title = "Tablet", dose = "1", due = today, anchor = today, dueTime = LocalTime.of(8, 0), every = 1, stock = 5.0, perDose = 1.0), listOf(pet))
        val before = repo.now()
        val undo = repo.tick(id, now)!!
        val entry = repo.now().entries.single()
        assertEquals(listOf(Kind.MEDICINE, "Tablet", "1", id, today), listOf(entry.kind, entry.title, entry.dose, entry.planId, entry.date))
        assertEquals(today.plusDays(1), repo.now().plan(id)!!.due)
        assertEquals(4.0, repo.now().plan(id)!!.stock!!, 0.0)
        undo()
        assertEquals(before, repo.now())
        repo.skip(id, now)!!
        assertEquals(today.plusDays(1), repo.now().plan(id)!!.due)
        assertTrue(repo.now().entries.isEmpty())
    }

    @Test fun `a second tap on the same reminder counts only once`() = runBlocking {
        val pet = pet()
        val id = repo.save(Plan(kind = Kind.MEDICINE, title = "Tablet", due = today, anchor = today, dueTime = LocalTime.of(8, 0), every = 1, stock = 5.0, perDose = 1.0), listOf(pet))
        val turn = repo.now().plan(id)!!.turn
        val taps = List(2) { async { repo.tick(id, now, turn = turn) } }.awaitAll()
        assertEquals(1, taps.count { it != null })
        assertEquals(1, repo.now().entries.size)
        assertEquals(today.plusDays(1) to 4.0, repo.now().plan(id)!!.let { it.due to it.stock })
    }

    @Test fun `a question waits for a visit, and its answer belongs to that`() = runBlocking {
        val pet = pet()
        val other = pet("Rex")
        val first = repo.save(VetQuestion(text = "Why?", noted = today), listOf(pet, other), today)
        val second = repo.save(VetQuestion(text = "How?", noted = today), listOf(pet), today)
        fun question(id: Long) = repo.library.value!!.questions.first { it.id == id }
        assertEquals(3, repo.now().questions.size)
        val visit = Entry(kind = Kind.VET, title = "Check-up", date = today)
        val id = repo.save(visit, listOf(pet), emptyList(), null, now, mapOf(first to " So. ", second to " "))
        assertEquals(Triple("So.", today, id), question(first).run { Triple(answer, answered, entryId) })
        assertTrue(question(second).open)
        // changed without a word about the questions: they stay as they are
        repo.save(repo.now().entry(id)!!.copy(note = "x"), listOf(pet), emptyList(), null, now)
        assertEquals("So.", question(first).answer)
        // deleted and brought back with the visit
        val before = repo.now()
        val undo = repo.removeEntry(id)
        assertEquals(2, repo.now().questions.size)
        undo()
        assertEquals(before, repo.now())
        // without its answer it is open again
        repo.save(repo.now().entry(id)!!, listOf(pet), emptyList(), null, now, mapOf(first to ""))
        assertEquals(VetQuestion(first, pet, "Why?", noted = today), question(first))
        repo.removeQuestion(second)()
        repo.removePet(pet)()
        assertEquals(3, repo.now().questions.size)
        repo.removePet(pet)
        assertEquals(listOf(other), repo.now().questions.map { it.petId })
    }

    @Test fun `what an older version has written is still there`() = runBlocking {
        val file = context.getDatabasePath("old.db").apply { parentFile!!.mkdirs(); delete() }
        val made = JSONObject(File("../shared/schemas/at.linuxio.noteket.data.Db/1.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            val tables = made.getJSONArray("entities")
            for (i in 0 until tables.length()) tables.getJSONObject(i).let { table ->
                fun run(sql: String) = old.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                run(table.getString("createSql"))
                table.optJSONArray("indices")?.let { all -> for (at in 0 until all.length()) run(all.getJSONObject(at).getString("createSql")) }
            }
            made.getJSONArray("setupQueries").let { all -> for (i in 0 until all.length()) old.execSQL(all.getString(i)) }
            old.execSQL("INSERT INTO vet (id, name, role, phone, email, address, hours, note, emergency) VALUES (4, 'Dr. Huber', '', '', '', '', '', '', 1)")
            old.version = 1
        }
        val new = Db.open(context, "old.db")
        try {
            assertEquals(Library(vets = listOf(Vet(4, "Dr. Huber", emergency = true))), new.tables().library())
            new.tables().put(VetQuestion(petId = 1, text = "Why?", noted = today))
            assertEquals("Why?", new.tables().questions().single().text)
        } finally {
            new.close()
        }
    }

    @Test fun `later is once, and what comes after it stays where it is`() = runBlocking {
        val pet = pet()
        val id = repo.save(Plan(kind = Kind.CARE, title = "Brushing", due = today, anchor = today, every = 1, unit = Every.WEEK), listOf(pet))
        val undo = repo.postpone(id, today.plusDays(2))!!
        assertEquals(today.plusDays(2), repo.now().plan(id)!!.due)
        repo.tick(id, now.plusDays(2))
        assertEquals("on its usual day again", today.plusDays(7), repo.now().plan(id)!!.due)
        undo()
        assertEquals(today, repo.now().plan(id)!!.due)
    }

    @Test fun `a vaccination plans its booster, once, however often it is given`() = runBlocking {
        val pet = pet()
        val until = today.plusYears(1)
        repo.save(Entry(kind = Kind.VACCINE, title = "Rabies", date = today, until = until), listOf(pet), emptyList(), Again(until), now)
        val plan = repo.now().plans.single()
        assertEquals(listOf(until, "Rabies", 0, listOf(14 * 1440, 0)), listOf(plan.due, plan.title, plan.every, plan.before))
        // the next one, by hand and spelt otherwise
        repo.save(Entry(kind = Kind.VACCINE, title = "rabies", date = until, until = until.plusYears(3)), listOf(pet), emptyList(), Again(until.plusYears(3)), now)
        assertEquals(until.plusYears(3), repo.now().plans.single().due)
        assertEquals(plan.id, repo.now().entries.first().planId)
        // another one is another plan
        repo.save(Entry(kind = Kind.VACCINE, title = "Leukaemia", date = today, until = until), listOf(pet), emptyList(), Again(until), now)
        assertEquals(2, repo.now().plans.size)
    }

    @Test fun `the evening's tablet from its reminder leaves out the morning's, and can be taken back`() = runBlocking {
        val pet = pet()
        val times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
        val id = repo.save(Plan(kind = Kind.MEDICINE, title = "Tablet", due = today, anchor = today, dueTime = times[0], times = times, every = 1, stock = 5.0, perDose = 1.0), listOf(pet))
        val before = repo.now()
        val undo = repo.tick(id, now.plusHours(9), turn = "$today 20:00")!!
        assertEquals(listOf(today.plusDays(1), times[0], 4.0), repo.now().plan(id)!!.let { listOf(it.due, it.dueTime, it.stock) })
        assertEquals(1, repo.now().entries.size)
        assertNull("a second tap", repo.tick(id, now.plusHours(9), turn = "$today 20:00"))
        undo()
        assertEquals(before, repo.now())
    }

    @Test fun `a vaccination of long ago does not move the next booster`() = runBlocking {
        val pet = pet()
        val until = today.plusYears(3)
        repo.save(Entry(kind = Kind.VACCINE, title = "Rabies", date = today, until = until), listOf(pet), emptyList(), Again(until), now)
        repo.save(Entry(kind = Kind.VACCINE, title = "Rabies", date = today.minusDays(700), until = today.plusDays(30)), listOf(pet), emptyList(), Again(today.plusDays(30)), now)
        assertEquals(until, repo.now().plans.single().due)
        assertEquals(2, repo.now().entries.size)
    }

    @Test fun `a check-up every year stays one when the next is on another day`() = runBlocking {
        val pet = pet()
        val id = repo.save(Plan(kind = Kind.VET, title = "Check-up", due = today, anchor = today, every = 1, unit = Every.YEAR), listOf(pet))
        repo.save(Entry(kind = Kind.VET, title = "Check-up", date = today, planId = id), listOf(pet), emptyList(), Again(today.plusDays(300), LocalTime.of(10, 0)), now)
        val plan = repo.now().plan(id)!!
        assertEquals(listOf(today.plusDays(300), 1, Every.YEAR, LocalTime.of(10, 0)), listOf(plan.due, plan.every, plan.unit, plan.dueTime))
        assertEquals(today.plusDays(300).plusYears(1), plan.copy().let { it.dayAfter(it.due) })
    }

    @Test fun `an appointment is over once the visit is written down`() = runBlocking {
        val pet = pet()
        val id = repo.save(Plan(kind = Kind.VET, title = "Teeth", due = today), listOf(pet))
        repo.save(Entry(kind = Kind.VET, title = "Teeth", date = today, planId = id), listOf(pet), emptyList(), null, now)
        assertTrue(repo.now().plan(id)!!.done)
        // changing the entry later does not tick it off again
        val entry = repo.now().entries.single()
        repo.save(entry.copy(note = "went well"), listOf(pet), emptyList(), null, now)
        assertEquals("went well", repo.now().entries.single().note)
        assertEquals(1, repo.now().entries.size)
    }

    @Test fun `one entry for several pets, with the same picture`() = runBlocking {
        val pets = listOf(pet(), pet("Rex"))
        val file = files.take(picture())
        repo.save(Entry(kind = Kind.PARASITE, title = "Worms", date = today), pets, listOf(file), null, now)
        assertEquals(pets.toSet(), repo.now().entries.map { it.petId }.toSet())
        assertEquals(2, repo.now().attachments.size)
        assertEquals(1, repo.now().fileNames().size)
    }

    @Test fun `entries that are written one by one lie where the database would put them`() = runBlocking {
        val pet = pet()
        val random = kotlin.random.Random(7)
        val undos = mutableListOf<Undo>()
        repeat(150) {
            val some = repo.now().entries
            val time = listOf(null, LocalTime.of(8, 0), LocalTime.of(8, 0, 30), LocalTime.of(20, 15)).random(random)
            when (if (some.size < 5) 0 else random.nextInt(4)) {
                0, 1 -> repo.save(Entry(kind = Kind.NOTE, title = "n$it", date = today.minusDays(random.nextInt(6)), time = time), listOf(pet), emptyList(), null, now)
                2 -> some.random(random).let { old -> repo.save(old.copy(date = today.minusDays(random.nextInt(6)), time = time), listOf(pet), emptyList(), null, now) }
                else -> if (undos.isNotEmpty() && random.nextBoolean()) undos.removeAt(random.nextInt(undos.size))() else undos += repo.removeEntry(some.random(random).id)
            }
            assertEquals(db.tables().library(), repo.now())
        }
        // those that were left alone are not even other objects
        val before = repo.now()
        val id = repo.save(Entry(kind = Kind.NOTE, title = "one more", date = today.minusDays(3)), listOf(pet), emptyList(), null, now)
        assertTrue(before.entries.all { it === repo.now().entry(it.id) } && repo.now().entry(id) != null)
    }

    @Test fun `what is read again after a change is what the database holds, and the rest stays what it was`() = runBlocking {
        suspend fun same() = assertEquals(db.tables().library(), repo.now())
        val pet = pet()
        same()
        val vet = repo.save(Vet(name = "Dr. Huber"))
        same()
        val entry = repo.save(Entry(kind = Kind.WEIGHT, value = 4000.0, date = today), listOf(pet), listOf(files.take(picture())), null, now)
        same()
        val food = repo.save(Food(name = "Crunchies"), listOf(Diet(petId = pet, perDay = 50.0, since = today.minusDays(9))), today)
        same()
        repo.save(repo.now().food(food)!!, listOf(repo.now().diets.single().copy(perDay = 60.0)), today)
        same()
        val plan = repo.save(Plan(kind = Kind.CARE, title = "Nails", due = today, anchor = today, every = 1, unit = Every.WEEK), listOf(pet))
        same()
        val before = repo.now()
        repo.postpone(plan, today.plusDays(1))
        same()
        assertTrue(repo.now().entries === before.entries && repo.now().attachments === before.attachments && repo.now().plans !== before.plans)
        assertEquals(entry, repo.now().weights(pet).single().id)
        val undone = repo.tick(plan, now)!!
        same()
        assertEquals(2, repo.now().entriesOf(pet).size)
        undone()
        same()
        assertEquals(1, repo.now().entriesOf(pet).size)
        for (undo in listOf(repo.removeEntry(entry), repo.removeFood(food), repo.removeVet(vet), repo.removePlan(plan), repo.removePet(pet)).reversed()) {
            same()
            undo()
            same()
        }
        assertEquals(1, repo.now().files(Owner.ENTRY, entry).size)
        repo.order(listOf(repo.now().pet(pet)!!))
        same()
        repo.replace(Library(pets = listOf(Pet(7, "Rex"))))
        same()
        // what failed half way is no part of the next state either
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER t BEFORE INSERT ON attachment BEGIN SELECT RAISE(ABORT, 'no'); END")
        assertThrows(android.database.SQLException::class.java) {
            runBlocking { repo.save(Entry(kind = Kind.NOTE, title = "half", date = today), listOf(7L), listOf(files.take(picture())), null, now) }
        }
        repo.save(Vet(name = "Clinic"))
        same()
        assertTrue(repo.now().entries.isEmpty())
    }

    @Test fun `what goes wrong half way leaves nothing behind`() = runBlocking {
        val pet = pet()
        val before = repo.now()
        // the second picture cannot be saved, because the table does not take it
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER t BEFORE INSERT ON attachment WHEN NEW.name = 'bad' BEGIN SELECT RAISE(ABORT, 'no'); END")
        val good = files.take(picture())
        assertThrows(android.database.SQLException::class.java) {
            runBlocking { repo.save(Entry(kind = Kind.NOTE, title = "half", date = today), listOf(pet), listOf(good, good.copy(file = "x", name = "bad")), null, now) }
        }
        assertEquals(before, db.tables().library())
        assertEquals(before, repo.now())
    }

    @Test fun `deleting a pet takes everything about it, and gives it all back`() = runBlocking {
        val pet = pet()
        val rex = pet("Rex")
        repo.save(Entry(kind = Kind.NOTE, title = "a", date = today), listOf(pet, rex), listOf(files.take(picture())), null, now)
        repo.save(Plan(title = "Nails", due = today), listOf(pet))
        repo.addPapers(pet, listOf(files.take(picture("b.jpg"))))
        repo.save(Food(name = "Crunchies"), listOf(Diet(petId = pet, perDay = 50.0, since = today)), today)
        val before = repo.now()
        val undo = repo.removePet(pet)
        val left = repo.now()
        assertEquals(listOf("Rex"), left.pets.map { it.name })
        assertEquals(listOf(1, 0, 0, 1), listOf(left.entries.size, left.plans.size, left.diets.size, left.attachments.size))
        undo()
        assertEquals(before, repo.now())
    }

    @Test fun `food, plans, contacts and questions have pictures, which go and come back with them`() = runBlocking {
        val pets = listOf(pet(), pet("Rex"))
        val (a, b) = listOf(files.take(picture()), files.take(picture("b.jpg")))
        val food = repo.save(Food(name = "Crunchies"), emptyList(), today, listOf(a, b))
        val vet = repo.save(Vet(name = "Dr. Huber"), listOf(a))
        val plan = repo.save(Plan(title = "Nails", due = today), pets, listOf(a))
        val question = repo.save(VetQuestion(text = "Is that normal?"), pets.take(1), today, listOf(b))
        val entry = repo.save(Entry(kind = Kind.VET, title = "Teeth", date = today), pets.take(1), listOf(b), null, now)
        val all = repo.now()
        fun names(library: Library, owner: Owner, id: Long) = library.files(owner, id).map { it.file }
        assertEquals(listOf(a.file, b.file), names(all, Owner.FOOD, food))
        assertEquals("one for each pet", 2, all.plans.count { names(all, Owner.PLAN, it.id) == listOf(a.file) })
        assertEquals(listOf(a.file), names(all, Owner.VET, vet))
        assertEquals(listOf(b.file), names(all, Owner.QUESTION, question))
        assertEquals(all, db.tables().library())

        // whoever only pauses a plan or adds a package says nothing about pictures
        repo.save(all.plan(plan)!!.copy(paused = true), pets.take(1))
        repo.save(all.food(food)!!.copy(stock = 5.0), emptyList(), today)
        assertEquals(all.attachments, repo.now().attachments)
        // one is taken away, the other stays the same row
        repo.save(all.food(food)!!, emptyList(), today, listOf(b))
        assertEquals(all.files(Owner.FOOD, food).drop(1), repo.now().files(Owner.FOOD, food))

        // with its answer the question goes with the visit
        repo.save(all.entry(entry)!!, pets.take(1), listOf(b), null, now, mapOf(question to "Yes"))
        val before = repo.now()
        for ((what, remove) in listOf<Pair<Owner, suspend () -> Undo>>(
            Owner.FOOD to { repo.removeFood(food) }, Owner.VET to { repo.removeVet(vet) }, Owner.PLAN to { repo.removePlan(plan) }, Owner.QUESTION to { repo.removeQuestion(question) },
            Owner.QUESTION to { repo.removeEntry(entry) }, Owner.PLAN to { repo.removePet(pets[0]) },
        )) {
            val undo = remove()
            assertTrue("$what", repo.now().attachments.count { it.owner == what } < before.attachments.count { it.owner == what })
            undo()
            assertEquals("$what", before, repo.now())
        }
        // of a deleted pet nothing is left, and the files wait in the trash
        repo.removePet(pets[0])
        assertEquals(listOf(Owner.FOOD, Owner.PLAN, Owner.VET), repo.now().attachments.map { it.owner }.sortedBy { it.name })
        assertEquals(setOf(a.file, b.file), repo.trash.fileNames())
    }

    @Test fun `another amount of food keeps what was before`() = runBlocking {
        val pet = pet()
        val food = repo.save(Food(name = "Crunchies"), listOf(Diet(petId = pet, perDay = 50.0, since = today.minusDays(10))), today.minusDays(10))
        val diet = repo.now().diets.single()
        repo.save(repo.now().food(food)!!, listOf(diet.copy(perDay = 60.0)), today)
        assertEquals(listOf(60.0 to null, 50.0 to today.minusDays(1)), repo.now().diets.map { it.perDay to it.until })
        // it does not get it any more
        repo.save(repo.now().food(food)!!, emptyList(), today.plusDays(1))
        assertTrue(repo.now().diets.all { it.until != null })
    }

    // ---- the trash ----

    @Test fun `what was deleted can be brought back weeks later, with its picture`() = runBlocking {
        val pet = pet()
        val picture = files.take(picture())
        val id = repo.save(Entry(kind = Kind.NOTE, title = "Moment", date = today), listOf(pet), listOf(picture), null, now)
        val before = repo.now()
        repo.removeEntry(id)
        // the app was closed since, and has cleared up
        files.file(picture.file).setLastModified(System.currentTimeMillis() - 20 * 24 * 3600_000L)
        val later = Repo(db, files, store, Trash(context))
        later.load()
        later.clean()
        val gone = later.trash.all.value.single()
        assertEquals("Mimi: Moment", gone.title)
        assertTrue(files.file(picture.file).exists())
        later.bringBack(gone)
        assertEquals(before, later.now())
        assertTrue(later.trash.all.value.isEmpty())
    }

    @Test fun `after thirty days it is gone for good`() = runBlocking {
        val pet = pet()
        val picture = files.take(picture())
        repo.save(Entry(kind = Kind.NOTE, title = "Moment", date = today), listOf(pet), listOf(picture), null, now)
        repo.trash.keep("old", Library(attachments = repo.now().attachments, entries = repo.now().entries), LocalDateTime.now().minusDays(31))
        repo.trash.keep("young", Library(), LocalDateTime.now().minusDays(29))
        repo.clean()
        assertEquals(listOf("young"), repo.trash.all.value.map { it.title })
    }

    @Test fun `undo empties the trash again`() = runBlocking {
        val pet = pet()
        val undo = repo.removePet(pet)
        assertEquals(listOf("Mimi"), repo.trash.all.value.map { it.title })
        undo()
        assertTrue(repo.trash.all.value.isEmpty())
        assertEquals(listOf("Mimi"), repo.now().pets.map { it.name })
    }

    @Test fun `an entry does not come back without its pet`() = runBlocking {
        val pet = pet()
        val id = repo.save(Entry(kind = Kind.NOTE, title = "Moment", date = today), listOf(pet), emptyList(), null, now)
        repo.removeEntry(id)
        repo.removePet(pet)
        val (first, second) = repo.trash.all.value.sortedBy { it.what.pets.size }
        assertThrows(IOException::class.java) { runBlocking { repo.bringBack(first) } }
        assertEquals("it is still in the trash", 2, repo.trash.all.value.size)
        repo.bringBack(second)
        repo.bringBack(first)
        assertEquals(1 to 1, repo.now().run { pets.size to entries.size })
    }

    // ---- pictures ----

    @Test fun `a picture comes in small, upright, and without the place it was taken at`() = runBlocking {
        val uri = picture(wide = 4000, high = 3000) {
            it.setAttribute(ExifInterface.TAG_ORIENTATION, "6")
            it.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:05:17 10:11:12")
            it.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "48/1,12/1,0/1")
            it.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
        }
        val taken = files.take(uri)
        val file = files.file(taken.file)
        assertEquals(LocalDate.of(2024, 5, 17), taken.day)
        assertEquals(file.sha256(), taken.sha256)
        val exif = ExifInterface(file.path)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { android.graphics.BitmapFactory.decodeFile(file.path, it) }
        assertEquals(2560, maxOf(size.outWidth, size.outHeight))
        assertNotNull(files.load(taken.file, 320))
    }

    @Test fun `a large picture does not push the small ones of the lists out of the memory`() = runBlocking {
        val all = (1..2).map { files.take(picture("$it.jpg", wide = 2560, high = 1920)).file }
        for (name in all) assertNotNull(files.load(name, Files.THUMB))
        for (name in all) assertEquals(2560, files.load(name, Files.LONGEST)!!.width)
        for (name in all) assertNotNull(files.ready(name, Files.THUMB))
    }

    @Test fun `a part of a picture becomes one of its own`() = runBlocking {
        val whole = files.load(files.take(picture(wide = 400, high = 300)).file, 1600)!!
        // the blue quarter is on the upper left
        val part = whole.cut(at.linuxio.noteket.ui.Cut(0f, 0f, 140f))
        assertEquals(140 to 140, part.width to part.height)
        assertTrue(Color.blue(part.getPixel(70, 70)) > 200 && Color.red(part.getPixel(70, 70)) < 60)
        val right = whole.cut(at.linuxio.noteket.ui.Cut(260f, 160f, 140f))
        assertTrue(Color.red(right.getPixel(70, 70)) > 200)
        // a little over the edge, as numbers with fractions can be
        assertEquals(300, whole.cut(at.linuxio.noteket.ui.Cut(100.4f, 0.3f, 300.2f)).width)
    }

    @Test fun `a file that is broken does not keep out the ones after it`() {
        val bad = Uri.fromFile(File(folder.root, "bad.jpg").apply { writeText("hello") })
        val taken = mutableListOf<Attachment>()
        assertThrows(NotReadable::class.java) { runBlocking { files.each(listOf(picture("a.jpg"), bad, picture("b.jpg")), taken) { files.take(it) } } }
        assertEquals(2, taken.size)
    }

    @Test fun `what is no picture is refused`() {
        val file = File(folder.root, "text.jpg").apply { writeText("hello") }
        assertThrows(NotReadable::class.java) { runBlocking { files.take(Uri.fromFile(file)) } }
        assertThrows(IllegalArgumentException::class.java) { files.file("../secret") }
    }

    @Test fun `files nobody needs go, but not at once`() = runBlocking {
        val pet = pet()
        val used = files.take(picture())
        val unused = files.take(picture("b.jpg"))
        repo.addPapers(pet, listOf(used))
        files.clean(repo.now().fileNames())
        assertTrue(files.file(unused.file).exists())
        files.file(unused.file).setLastModified(System.currentTimeMillis() - 48 * 3600_000L)
        files.file(used.file).setLastModified(System.currentTimeMillis() - 48 * 3600_000L)
        files.clean(repo.now().fileNames())
        assertFalse(files.file(unused.file).exists())
        assertTrue(files.file(used.file).exists())
    }

    // ---- backups ----

    private suspend fun fill() {
        val pet = pet()
        repo.save(Entry(kind = Kind.NOTE, title = "Moment", date = today), listOf(pet), listOf(files.take(picture())), null, now)
    }

    @Test fun `a backup is due after a change, and only then`() = runBlocking {
        assertFalse(backup.due())
        fill()
        assertTrue(backup.due())
        assertTrue(backup.runIfDue())
        assertEquals(1, place.list()!!.size)
        assertFalse(backup.due())
        repo.save(Vet(name = "Dr. Huber"))
        // changed, but the last one is young
        assertFalse(backup.due())
        assertTrue(backup.due(System.currentTimeMillis() + 23 * 3600_000L))
        store.settings { it.copy(backupEvery = BackupEvery.NEVER) }
        assertFalse(backup.due(System.currentTimeMillis() + 1000 * 3600_000L))
    }

    @Test fun `two jobs at once make one backup`() = runBlocking {
        fill()
        var made = 0
        val counted = Backup(context, repo, files, store, OpenVault, "7f3a") { made++; Plain(place) }
        val jobs = List(2) { async { counted.runIfDue() } }
        assertEquals(listOf(true, true), jobs.awaitAll())
        assertEquals(1, made)
    }

    @Test fun `an app without anything in it never makes a backup`() {
        assertThrows(IOException::class.java) { runBlocking { backup.run() } }
        assertEquals("", store.memory.value.backupError)
        assertEquals(0, place.list()!!.size)
    }

    @Test fun `everything comes back, on another phone too`() = runBlocking {
        fill()
        store.settings { it.copy(hue = 5) }
        val before = repo.now()
        backup.run()
        val saved = File(folder.root, "copy.zip").also { place.listFiles()!!.single().copyTo(it) }
        // the other phone has neither the pictures nor the database
        files.file(before.attachments.single().file).delete()
        repo.replace(Library())
        store.settings { Settings() }
        val contents = backup.check(Uri.fromFile(saved))
        assertTrue("looking at it changes nothing", repo.now().empty)
        assertEquals(before, contents.library)
        backup.restore(Uri.fromFile(saved))
        assertEquals(before, repo.now())
        assertEquals(5, store.settings.value.hue)
        assertEquals(before.attachments.single().sha256, files.file(before.attachments.single().file).sha256())
        assertNull("there was nothing before", backup.beforeRestore())
    }

    @Test fun `restoring can be undone`() = runBlocking {
        fill()
        backup.run()
        val old = place.listFiles()!!.single()
        pet("Rex")
        val before = repo.now()
        backup.restore(Uri.fromFile(old))
        assertEquals(listOf("Mimi"), repo.now().pets.map { it.name })
        backup.restore(backup.beforeRestore()!!.uri)
        assertEquals(before, repo.now())
        assertNull(backup.beforeRestore())
    }

    @Test fun `a damaged backup changes nothing`() = runBlocking {
        fill()
        backup.run()
        val file = place.listFiles()!!.single()
        val before = repo.now()
        file.writeBytes(file.readBytes().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() })
        assertThrows(IOException::class.java) { runBlocking { backup.restore(Uri.fromFile(file)) } }
        assertEquals(before, repo.now())
    }

    @Test fun `a backup that names files elsewhere, or impossible things, is not taken`() = runBlocking {
        fill()
        val before = repo.now()
        val pet = Pet(id = 1, name = "Rex")
        val bad = mapOf(
            "a file" to Library(pets = listOf(pet.copy(photo = "../../databases/noteket.db"))),
            "a day" to Library(pets = listOf(pet.copy(birthday = LocalDate.of(1, 1, 1)))),
            "a score" to Library(pets = listOf(pet), entries = listOf(Entry(1, 1, Kind.SYMPTOM, today, score = 9))),
            "a plan" to Library(pets = listOf(pet), plans = listOf(Plan(1, 1, due = today, anchor = today, every = -1))),
        )
        for ((what, library) in bad) {
            val file = File(folder.root, "bad.zip")
            file.outputStream().use { Archive.write(it, Contents(library = library), null, files::file) }
            assertThrows(what, BadBackup::class.java) { runBlocking { backup.check(Uri.fromFile(file)) } }
            assertThrows(what, BadBackup::class.java) { runBlocking { backup.restore(Uri.fromFile(file)) } }
            assertEquals(what, before, repo.now())
        }
    }

    @Test fun `whatever somebody types can be backed up`() = runBlocking {
        val pet = pet()
        repo.save(Entry(kind = Kind.WEIGHT, date = today, value = 9_999_999.0 * 1000, note = "\u0000 \uD83D 🐈"), listOf(pet), emptyList(), null, now)
        repo.save(Plan(title = "x".repeat(100_000), due = today.plusYears(999), anchor = today, every = 999, unit = Every.YEAR), listOf(pet))
        backup.run()
        assertEquals("", store.memory.value.backupError)
        backup.check(Uri.fromFile(place.listFiles()!!.single()))
        Unit
    }

    @Test fun `without room for all of it nothing is restored`() = runBlocking {
        fill()
        backup.run()
        val before = repo.now()
        ShadowStatFs.registerStats(context.filesDir, 1_000_000, 100, 100)
        assertThrows(IOException::class.java) { runBlocking { backup.restore(Uri.fromFile(place.listFiles()!!.single())) } }
        assertEquals(before, repo.now())
    }

    @Test fun `encrypted, it opens here by itself and elsewhere with the passphrase`() = runBlocking {
        fill()
        backup.setPassphrase("long enough")
        val name = backup.run()
        assertTrue(name.endsWith(".noteket"))
        val uri = Uri.fromFile(File(place, name))
        assertEquals(1, backup.check(uri).library.pets.size)
        store.memory { it.copy(sealedKey = "") }
        assertThrows(NeedsPassphrase::class.java) { runBlocking { backup.check(uri) } }
        assertThrows(WrongPassphrase::class.java) { runBlocking { backup.check(uri, "something else") } }
        assertEquals(1, backup.check(uri, "long enough").library.pets.size)
    }

    @Test fun `what goes wrong is kept and told, and is over with the next good one`() = runBlocking {
        fill()
        val blocked = File(folder.root, "file").apply { writeText("not a folder") }
        store.settings { it.copy(backupFolder = blocked.path) }
        assertFalse(backup.runIfDue())
        assertTrue(store.memory.value.backupError.isNotEmpty())
        assertTrue("it is still due", backup.due())
        store.settings { it.copy(backupFolder = null) }
        assertTrue(backup.runIfDue())
        assertEquals("", store.memory.value.backupError)
        assertEquals(0L, store.memory.value.backupErrorSince)
    }

    @Test fun `old ones are cleared away, those of others are not`() = runBlocking {
        fill()
        val at = LocalDateTime.now()
        val own = (1L..9L).map { Names.make("7f3a", at.minusHours(it), false) }
        val other = Names.make("bbbb", at.minusDays(400), false)
        for (name in own + other + "holiday.zip") File(place, name).writeText("old")
        backup.run()
        val left = place.list()!!.toSet()
        assertTrue(other in left && "holiday.zip" in left)
        assertTrue(own.take(4).all { it in left })
        assertTrue(left.size <= 5 + 2 + 3)
        assertFalse(left.any { it.endsWith(".part") })
    }
}
