package at.linuxio.noteket

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import at.linuxio.noteket.data.*
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.minusMonths
import at.linuxio.noteket.logic.minusYears
import at.linuxio.noteket.logic.toLocalDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** A household with some history, for tests and for the pictures in the README. */
object Example {
    val now: LocalDateTime = LocalDateTime.of(2026, 12, 25, 14, 30)
    private val today = now.toLocalDate()

    /** A picture that looks a little like an animal in the evening sun. */
    fun picture(sky: Int, ground: Int, fur: Int, ears: Boolean): Bitmap = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 900f, sky, ground, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 900f, 900f, paint)
        paint.shader = null
        paint.color = fur
        canvas.drawOval(230f, 560f, 670f, 1100f, paint)
        canvas.drawCircle(450f, 430f, 190f, paint)
        val path = android.graphics.Path()
        if (ears) {
            path.moveTo(285f, 370f); path.lineTo(290f, 170f); path.lineTo(420f, 260f); path.close()
            path.moveTo(615f, 370f); path.lineTo(610f, 170f); path.lineTo(480f, 260f); path.close()
        } else {
            path.addOval(210f, 270f, 330f, 560f, android.graphics.Path.Direction.CW)
            path.addOval(570f, 270f, 690f, 560f, android.graphics.Path.Direction.CW)
        }
        canvas.drawPath(path, paint)
        paint.color = Color.rgb(30, 30, 28)
        canvas.drawCircle(385f, 410f, 20f, paint)
        canvas.drawCircle(515f, 410f, 20f, paint)
        canvas.drawOval(425f, 480f, 475f, 512f, paint)
    }

    /** A package as it stands in the cupboard. */
    fun parcel(ground: Int, label: Int, word: String): Bitmap = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(226, 220, 210))
        paint.color = ground
        canvas.drawRoundRect(220f, 110f, 680f, 830f, 30f, 30f, paint)
        paint.color = label
        canvas.drawRect(220f, 330f, 680f, 600f, paint)
        paint.color = ground
        paint.textSize = 110f
        paint.isFakeBoldText = true
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(word, 450f, 505f, paint)
    }

    suspend fun fill(app: App) {
        val repo = app.repo
        val files = app.files
        val cat = files.keep(picture(Color.rgb(250, 214, 165), Color.rgb(214, 140, 100), Color.rgb(92, 84, 80), true), today.minusDays(3))
        val dog = files.keep(picture(Color.rgb(176, 214, 232), Color.rgb(120, 168, 110), Color.rgb(196, 142, 84), false), today.minusDays(20))
        val sofa = files.keep(picture(Color.rgb(214, 200, 232), Color.rgb(150, 120, 170), Color.rgb(92, 84, 80), true), today.minusDays(40))
        val huber = repo.save(Vet(name = "Dr. Huber", role = "Vet", phone = "+43 1 5550123", address = "Hauptstraße 12\n1040 Wien", hours = "Mon to Fri 8 to 12, 15 to 18", email = "praxis@example.org"))
        repo.save(Vet(name = "Animal clinic", role = "Clinic", phone = "+43 1 5550199", address = "Ringstraße 1, Wien", emergency = true))
        val mimi = repo.save(
            Pet(
                name = "Mimi", species = Species.CAT, breed = "European shorthair", sex = Sex.FEMALE, neutered = true, birthday = LocalDate.of(2021, 1, 4), adopted = LocalDate.of(2021, 4, 2), looks = "Grey tabby, white paws",
                chip = "040098100123456", passport = "AT 0123456", insurer = "Pfotenschutz", insuranceNumber = "K-4711", allergies = "Chicken: itching and diarrhoea", vetId = huber, hue = 0, photo = cat.file, weightMin = 3800.0, weightMax = 4600.0,
                habits = "Hides under the bed when visitors come. Drinks only from the glass in the bathroom.",
            ),
        )
        val rex = repo.save(Pet(name = "Rex", species = Species.DOG, breed = "Labrador mix", sex = Sex.MALE, birthday = LocalDate.of(2018, 5, 20), birthdayGuess = true, size = Size.LARGE, hue = 6, photo = dog.file, conditions = "Arthritis in the left hip", vetId = huber))
        repo.save(Pet(name = "Hoppel", species = Species.RABBIT, birthday = LocalDate.of(2024, 3, 1), hue = 3))
        repo.save(Pet(name = "Oma Lisl", species = Species.CAT, birthday = LocalDate.of(2005, 5, 1), died = LocalDate.of(2023, 11, 9), hue = 8))
        suspend fun add(entry: Entry, pets: List<Long>, vararg pictures: Attachment, again: Again? = null) = repo.save(entry, pets, pictures.toList(), again, now)
        for ((i, grams) in listOf(3950, 4020, 4100, 4080, 4190, 4240, 4210, 4290, 4350).withIndex()) add(Entry(kind = Kind.WEIGHT, date = today.minusDays(400L - i * 49), value = grams.toDouble(), score = if (i == 8) 5 else null), listOf(mimi))
        for ((i, grams) in listOf(31200, 31500, 31000, 30800, 28900).withIndex()) add(Entry(kind = Kind.WEIGHT, date = today.minusDays(120L - i * 29), value = grams.toDouble()), listOf(rex))
        add(Entry(kind = Kind.VACCINE, title = "Panleukopenia and cat flu", date = today.minusMonths(11), until = today.plusDays(26), batch = "A123B", vetId = huber, cost = 6800), listOf(mimi), again = Again(today.plusDays(26)))
        add(Entry(kind = Kind.VACCINE, title = "Rabies", date = today.minusYears(3).minusDays(9), until = today.minusDays(9), vetId = huber, cost = 4500), listOf(rex))
        add(Entry(kind = Kind.VET, title = "Teeth", date = today.minusDays(33), time = LocalTime.of(10, 30), diagnosis = "Tartar, one loose tooth", treatment = "Tooth pulled, soft food for a week", vetId = huber, cost = 18450), listOf(mimi))
        add(Entry(kind = Kind.PARASITE, title = "Ticks and fleas", dose = "Spot-on, one pipette", date = today.minusDays(24), cost = 2390), listOf(mimi, rex), again = Again(today.plusDays(4), every = 4, unit = Every.WEEK))
        add(Entry(kind = Kind.SYMPTOM, title = "Limping", note = "Left hind leg, after the long walk", score = 2, date = today.minusDays(2), time = LocalTime.of(18, 0)), listOf(rex))
        add(Entry(kind = Kind.NOTE, title = "First snow", note = "Did not want to come in again", date = today.minusDays(3)), listOf(mimi), cat, sofa)
        add(Entry(kind = Kind.PURCHASE, title = "Scratching post", date = today.minusDays(50), cost = 8990), listOf(mimi))
        for (i in 0..5) add(Entry(kind = Kind.PURCHASE, title = "Food", date = today.minusDays(20L + i * 45), cost = 5490L + i * 310), listOf(rex))
        add(Entry(kind = Kind.FOOD, title = "Treat", score = 2, date = today.minusDays(6)), listOf(rex))
        for (i in 0..6) add(Entry(kind = Kind.MEASURE, measure = Measure.BREATHS, value = 22.0 + i % 3 * 2, date = today.minusDays(30L - i * 4), time = LocalTime.of(21, 0)), listOf(mimi))
        repo.save(Plan(kind = Kind.MEDICINE, title = "Meloxicam", dose = "1 tablet with food", due = today, anchor = today, dueTime = LocalTime.of(8, 0), times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), every = 1, stock = 11.0, perDose = 1.0, nag = true), listOf(rex), listOf(files.keep(parcel(Color.rgb(40, 96, 150), Color.WHITE, "Melox"), today)))
        repo.save(Plan(kind = Kind.VET, title = "Check-up", due = today.plusDays(5), dueTime = LocalTime.of(10, 30), before = listOf(120, 1440), vetId = huber, note = "Bring a stool sample"), listOf(rex))
        repo.save(Plan(kind = Kind.CARE, title = "Nails", due = today, anchor = today, every = 6, unit = Every.WEEK, fromDone = true), listOf(mimi))
        repo.save(Food(name = "Light & Fit", brand = "Hundeglück", type = FoodType.DRY, kcal = 345.0, pack = 12000.0, stock = 1400.0, stockDay = today, warn = 5), listOf(Diet(petId = rex, perDay = 340.0, meals = "Half at 7:00, half at 18:00", since = today.minusDays(200), verdict = Verdict.EATS)), today, listOf(files.keep(parcel(Color.rgb(150, 60, 40), Color.rgb(250, 226, 170), "Light"), today)))
        repo.save(Food(name = "Salmon pâté", brand = "Miez", type = FoodType.WET, kcal = 92.0, pack = 85.0, stock = 4080.0, stockDay = today), listOf(Diet(petId = mimi, perDay = 170.0, meals = "One bowl in the morning, one in the evening", since = today.minusDays(60), verdict = Verdict.LOVES)), today)
        repo.addPapers(mimi, listOf(sofa))
        repo.save(VetQuestion(text = "Is limping after a long walk normal at his age?", noted = today.minusDays(2)), listOf(rex), today)
        repo.save(VetQuestion(text = "Can the tablets be given for longer than a month?", noted = today.minusDays(1)), listOf(rex), today)
        val teeth = repo.now().entries.first { it.title == "Teeth" }
        repo.save(VetQuestion(text = "How often should her teeth be brushed?", answer = "Every second day, with a soft brush", noted = today.minusDays(40), answered = teeth.date, entryId = teeth.id), listOf(mimi), today)
    }
}
