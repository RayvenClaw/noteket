package at.linuxio.noteket.report

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Measure
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.Sex
import at.linuxio.noteket.logic.active
import at.linuxio.noteket.logic.age
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.fact
import at.linuxio.noteket.logic.heading
import at.linuxio.noteket.logic.name
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.number
import at.linuxio.noteket.logic.parts
import at.linuxio.noteket.logic.plain
import at.linuxio.noteket.logic.rhythm
import at.linuxio.noteket.logic.scale
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.weight
import at.linuxio.noteket.logic.weightChange
import at.linuxio.noteket.logic.weights
import java.io.OutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What can stand in a report. */
enum class Part(val label: String) {
    DETAILS("Details and numbers"), HEALTH("Allergies and conditions"), HABITS("Good to know"), VACCINES("Vaccinations and parasite control"),
    PLANS("Medicine and what is due"), FOOD("Food"), WEIGHT("Weight"), VISITS("Vet visits"), SYMPTOMS("Symptoms and measurements"), DIARY("Notes and care"), CONTACTS("Contacts"),
}

val forVet = setOf(Part.DETAILS, Part.HEALTH, Part.VACCINES, Part.PLANS, Part.FOOD, Part.WEIGHT, Part.VISITS, Part.SYMPTOMS)
val forSitter = setOf(Part.DETAILS, Part.HEALTH, Part.HABITS, Part.PLANS, Part.FOOD, Part.CONTACTS)

/** Where pages are drawn: into a PDF, or in the tests into pictures. */
interface Pages {
    fun start(number: Int): Canvas
    fun finish()
}

/** Writes a PDF about one pet. Everything is made on the phone. */
fun writeReport(out: OutputStream, library: Library, pet: Pet, chosen: Set<Part>, from: LocalDate?, today: LocalDate, settings: Settings, photo: Bitmap?) {
    val pdf = PdfDocument()
    try {
        var page: PdfDocument.Page? = null
        val pages = object : Pages {
            override fun start(number: Int): Canvas = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create()).also { page = it }.canvas
            override fun finish() = pdf.finishPage(page)
        }
        drawReport(pages, library, pet, chosen, from, today, settings, photo)
        pdf.writeTo(out)
    } finally {
        pdf.close()
    }
}

/** A4 in points. */
const val WIDTH = 595
const val HEIGHT = 842

fun drawReport(pages: Pages, library: Library, pet: Pet, chosen: Set<Part>, from: LocalDate?, today: LocalDate, settings: Settings, photo: Bitmap?) {
    val paper = Paper(pages, "${pet.name}  ·  noteket  ·  ${today.text()}")
    val imperial = settings.imperial
    val entries = library.entries.filter { it.petId == pet.id && (from == null || it.date >= from) }
    fun entries(vararg kinds: Kind) = entries.filter { it.kind in kinds }
    paper.title(pet.name, parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.sex.takeIf { it != Sex.UNKNOWN }?.label, if (pet.neutered) "neutered" else null, pet.age(today)), photo)
    if (Part.HEALTH in chosen && (pet.allergies.isNotBlank() || pet.conditions.isNotBlank())) {
        if (pet.allergies.isNotBlank()) paper.warning("Allergies", pet.allergies)
        if (pet.conditions.isNotBlank()) paper.warning("Conditions", pet.conditions)
    }
    if (Part.DETAILS in chosen) paper.facts(
        "Details",
        listOf(
            "Birthday" to pet.birthday?.let { (if (pet.birthdayGuess) "about " else "") + it.text() }, "Looks" to pet.looks, "Microchip" to pet.chip, "Tag or registration" to pet.tag,
            "Pet passport" to pet.passport, "Insurance" to parts(pet.insurer, pet.insuranceNumber), "Blood group" to pet.blood,
            "Weight" to library.weights(pet.id).lastOrNull()?.let { "${weight(it.value!!, imperial)} on ${it.date.text()}" },
        ),
    )
    if (Part.HABITS in chosen && (pet.habits.isNotBlank() || pet.note.isNotBlank())) {
        paper.heading("Good to know")
        paper.text(listOf(pet.habits, pet.note).filter(String::isNotBlank).joinToString("\n"))
    }
    if (Part.FOOD in chosen) {
        val diets = library.diets.filter { it.petId == pet.id && it.active(today) }
        paper.table("Food", listOf("What" to 0.36f, "How much" to 0.18f, "When and how" to 0.46f), diets.mapNotNull { diet ->
            val food = library.food(diet.foodId) ?: return@mapNotNull null
            listOf(parts(food.name, food.brand), diet.perDay?.let { "${number(it, 0)} g a day" }.orEmpty(), parts(diet.meals, diet.verdict?.label, food.note))
        })
    }
    if (Part.PLANS in chosen) {
        val plans = library.plans.filter { it.petId == pet.id && it.open }
        paper.table("Medicine", listOf("What" to 0.34f, "How much" to 0.22f, "When" to 0.44f), plans.filter { it.kind == Kind.MEDICINE }.map {
            listOf(it.name, it.dose, parts(it.rhythm(), it.last?.let { day -> "until ${day.text()}" }, it.note))
        })
        paper.table("Due next", listOf("When" to 0.24f, "What" to 0.34f, "Notes" to 0.42f), plans.filter { it.kind != Kind.MEDICINE }.map {
            listOf(it.dueTime?.let { time -> it.due.atTime(time).near(today) } ?: it.due.near(today), it.name, parts(it.dose, it.note, if (it.every > 0) it.rhythm().lowercase() else null, library.vet(it.vetId)?.name))
        })
    }
    if (Part.VACCINES in chosen) {
        // which protection there is does not depend on the time chosen
        val vaccines = library.entries.filter { it.petId == pet.id && it.kind == Kind.VACCINE }.let { all -> if (from == null) all else all.distinctBy { plain(it.title) } }
        paper.table("Vaccinations", listOf("Against" to 0.34f, "Given" to 0.16f, "Protects until" to 0.18f, "Batch and vet" to 0.32f), vaccines.map {
            listOf(it.heading(), it.date.text(), it.until?.let { day -> day.text() + if (day < today) " (over)" else "" }.orEmpty(), parts(it.batch, library.vet(it.vetId)?.name))
        })
        paper.table("Worms, ticks and fleas", listOf("Against" to 0.34f, "Given" to 0.18f, "Product" to 0.48f), entries(Kind.PARASITE).map { listOf(it.heading(), it.date.text(), parts(it.dose, it.note)) })
    }
    if (Part.WEIGHT in chosen) {
        val all = library.weights(pet.id).filter { from == null || it.date >= from }
        if (all.isNotEmpty()) {
            paper.heading("Weight", if (all.size > 1) 170f else 58f)
            if (all.size > 1) paper.chart(all.map { it.date to it.value!! }) { weight(it, imperial) }
            paper.rows(listOf("Day" to 0.2f, "Weight" to 0.18f, "Change" to 0.18f, "Notes" to 0.44f), all.withIndex().reversed().map { (i, it) ->
                listOf(it.date.text(), weight(it.value!!, imperial), all.getOrNull(i - 1)?.let { old -> weightChange(it.value - old.value!!, imperial) }.orEmpty(), parts(it.fact(library), it.note))
            })
        }
    }
    if (Part.VISITS in chosen) paper.table("Vet visits", listOf("Day" to 0.16f, "What for" to 0.24f, "Findings" to 0.3f, "Treatment and notes" to 0.3f), entries(Kind.VET).map {
        listOf(it.date.text(), parts(it.heading(), library.vet(it.vetId)?.name), it.diagnosis, parts(it.treatment, it.note))
    })
    if (Part.SYMPTOMS in chosen) {
        paper.table("Symptoms", listOf("Day" to 0.2f, "What" to 0.28f, "How bad, and until when" to 0.24f, "Notes" to 0.28f), entries(Kind.SYMPTOM, Kind.HEAT).map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), it.fact(library), it.note) })
        for ((measure, some) in entries(Kind.MEASURE).filter { it.value != null }.groupBy { it.measure ?: Measure.OTHER }) {
            paper.table(measure.label, listOf("Day" to 0.24f, "Value" to 0.3f, "Notes" to 0.46f), some.map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), it.note) })
        }
        paper.table("Medicine given", listOf("Day" to 0.24f, "What" to 0.34f, "How much and notes" to 0.42f), entries(Kind.MEDICINE).take(60).map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), parts(it.dose, it.note)) })
        paper.table("Appetite", listOf("Day" to 0.2f, "What" to 0.3f, "Notes" to 0.5f), entries(Kind.FOOD).map { listOf(it.date.text(), parts(it.fact(library), it.title), it.note) })
    }
    if (Part.DIARY in chosen) paper.table("Notes and care", listOf("Day" to 0.18f, "What" to 0.32f, "Notes" to 0.5f), entries(Kind.NOTE, Kind.CARE).map { listOf(it.date.text(), it.heading(), it.note) })
    if (Part.CONTACTS in chosen) paper.table("Contacts", listOf("Who" to 0.3f, "Phone" to 0.22f, "Address, hours and notes" to 0.48f), library.vets.sortedByDescending { it.emergency }.map {
        listOf(parts(it.name, it.role, if (it.emergency) "for emergencies" else null), it.phone, parts(it.address.replace("\n", ", "), it.hours.replace("\n", ", "), it.note))
    })
    paper.finish()
}

/** How much there would be to read, so that nobody sends an empty report. */
fun Library.reportEntries(pet: Pet, from: LocalDate?) = count(entries.count { it.petId == pet.id && (from == null || it.date >= from) }, "entry", "entries")

/** A4 pages that fill from top to bottom. All sizes are points. */
private class Paper(private val pages: Pages, private val foot: String) {
    private var page: Canvas? = null
    private var number = 0
    private var y = 0f
    private val canvas get() = page!!

    private val left = 48f
    private val wide = WIDTH - 2 * left
    private val bottom = HEIGHT - 56f

    private fun ink(size: Float, color: Int = TEXT, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun turn() {
        finishPage()
        number++
        page = pages.start(number)
        y = 48f
    }

    private fun finishPage() {
        val done = page ?: return
        val small = ink(8f, MUTED)
        done.drawText(foot, left, HEIGHT - 28f, small)
        done.drawText("$number", WIDTH - left - small.measureText("$number"), HEIGHT - 28f, small)
        pages.finish()
        page = null
    }

    private fun room(height: Float) {
        if (page == null || y + height > bottom) turn()
    }

    private fun layout(text: String, ink: TextPaint, width: Float) =
        StaticLayout.Builder.obtain(text, 0, text.length, ink, width.toInt().coerceAtLeast(1)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(1.5f, 1f).build()

    private fun draw(layout: StaticLayout, x: Float, top: Float) {
        canvas.save()
        canvas.translate(x, top)
        layout.draw(canvas)
        canvas.restore()
    }

    fun title(name: String, about: String, photo: Bitmap?) {
        turn()
        val x = if (photo != null) left + 78f else left
        if (photo != null) {
            val size = 64f
            val scale = size / minOf(photo.width, photo.height)
            val shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(left - (photo.width * scale - size) / 2, y - (photo.height * scale - size) / 2)
            })
            canvas.drawCircle(left + size / 2, y + size / 2, size / 2, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        }
        val width = WIDTH - left - x
        canvas.drawText(TextUtils.ellipsize(name, ink(26f, ACCENT, true), width, TextUtils.TruncateAt.END).toString(), x, y + 28f, ink(26f, ACCENT, true))
        val below = layout(about, ink(11f, MUTED), width)
        draw(below, x, y + 38f)
        y += maxOf(if (photo != null) 72f else 0f, 42f + below.height) + 8f
    }

    /** Never alone at the end of a page: [below] is what must fit under it. */
    fun heading(text: String, below: Float = 58f) {
        room(33f + below)
        y += 12f
        canvas.drawText(text, left, y + 13f, ink(13.5f, ACCENT, true))
        y += 21f
    }

    fun text(text: String) {
        for (piece in text.split('\n')) {
            val lines = layout(piece, ink(10f), wide)
            // a long text goes on on the next page, line by line
            for (i in 0 until lines.lineCount) {
                val height = (lines.getLineBottom(i) - lines.getLineTop(i)).toFloat()
                room(height)
                canvas.drawText(piece.substring(lines.getLineStart(i), lines.getLineEnd(i)).trimEnd(), left, y + lines.getLineBaseline(i) - lines.getLineTop(i), ink(10f))
                y += height
            }
        }
    }

    fun warning(title: String, text: String) {
        val head = layout(title, ink(9.5f, WARN, true), wide - 20f)
        val lines = layout(text, ink(10f, WARN), wide - 20f)
        val height = head.height + lines.height + 16f
        room(height + 8f)
        canvas.drawRoundRect(left, y, left + wide, y + height, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WARN_GROUND })
        draw(head, left + 10f, y + 7f)
        draw(lines, left + 10f, y + 8f + head.height)
        y += height + 8f
    }

    fun facts(title: String, all: List<Pair<String, String?>>) {
        val some = all.filter { !it.second.isNullOrBlank() }
        if (some.isEmpty()) return
        heading(title)
        val half = (wide - 16f) / 2
        for (line in some.chunked(2)) {
            val cells = line.map { layout(it.first, ink(8.5f, MUTED), half) to layout(it.second!!, ink(10f), half) }
            val height = cells.maxOf { it.first.height + it.second.height } + 7f
            room(height)
            cells.forEachIndexed { i, (name, value) ->
                draw(name, left + i * (half + 16f), y)
                draw(value, left + i * (half + 16f), y + name.height)
            }
            y += height
        }
    }

    fun table(title: String, head: List<Pair<String, Float>>, rows: List<List<String>>) {
        if (rows.isEmpty()) return
        heading(title)
        rows(head, rows)
    }

    fun rows(head: List<Pair<String, Float>>, rows: List<List<String>>) {
        val line = Paint().apply { color = LINE; strokeWidth = 0.6f }
        fun row(cells: List<String>, ink: TextPaint) {
            val some = cells.mapIndexed { i, text -> layout(text, ink, head[i].second * wide - 8f) }
            // one entry may be longer than a page; what does not fit on a whole one is cut
            val height = (some.maxOf { it.height } + 8f).coerceAtMost(bottom - 90f)
            if (y + height > bottom) {
                turn()
                if (ink.color == TEXT) row(head.map { it.first }, ink(8.5f, MUTED, true))
            }
            var x = left
            canvas.save()
            canvas.clipRect(left, y, left + wide, y + height)
            some.forEachIndexed { i, cell ->
                draw(cell, x, y + 4f)
                x += head[i].second * wide
            }
            canvas.restore()
            y += height
            canvas.drawLine(left, y, left + wide, y, line)
        }
        room(50f)
        row(head.map { it.first }, ink(8.5f, MUTED, true))
        for (cells in rows) row(cells, ink(9.5f))
        y += 4f
    }

    fun chart(points: List<Pair<LocalDate, Double>>, text: (Double) -> String) {
        val height = 130f
        room(height + 30f)
        val scale = scale(points.minOf { it.second }, points.maxOf { it.second }, 3)
        val small = ink(8f, MUTED)
        val x0 = left + scale.ticks.maxOf { small.measureText(text(it)) } + 8f
        val x1 = left + wide - 6f
        val y0 = y + height
        val span = ChronoUnit.DAYS.between(points.first().first, points.last().first).coerceAtLeast(1).toFloat()
        fun x(day: LocalDate) = x0 + ChronoUnit.DAYS.between(points.first().first, day) / span * (x1 - x0)
        fun y(value: Double) = (y0 - (value - scale.from) / (scale.to - scale.from) * (height - 10f)).toFloat()
        val grid = Paint().apply { color = LINE; strokeWidth = 0.6f }
        for (tick in scale.ticks) {
            canvas.drawLine(x0, y(tick), x1, y(tick), grid)
            canvas.drawText(text(tick), left, y(tick) + 3f, small)
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; strokeWidth = 1.6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val path = android.graphics.Path()
        points.forEachIndexed { i, (day, value) -> if (i == 0) path.moveTo(x(day), y(value)) else path.lineTo(x(day), y(value)) }
        canvas.drawPath(path, stroke)
        if (points.size <= 40) for ((day, value) in points) canvas.drawCircle(x(day), y(value), 2.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT })
        canvas.drawText(points.first().first.text(), x0, y0 + 13f, small)
        val end = points.last().first.text()
        canvas.drawText(end, x1 - small.measureText(end), y0 + 13f, small)
        y = y0 + 24f
    }

    fun finish() = finishPage()

    private companion object {
        const val TEXT = 0xff171d1c.toInt()
        const val MUTED = 0xff4a5452.toInt()
        const val ACCENT = 0xff0b5f5b.toInt()
        const val LINE = 0xffd6dedb.toInt()
        const val WARN = 0xff7a4f08.toInt()
        const val WARN_GROUND = 0xfff7efdb.toInt()
    }
}

