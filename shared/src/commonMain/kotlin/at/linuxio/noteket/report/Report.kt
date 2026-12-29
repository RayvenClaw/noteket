package at.linuxio.noteket.report

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Measure
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.data.Sex
import at.linuxio.noteket.logic.active
import at.linuxio.noteket.logic.age
import at.linuxio.noteket.logic.atTime
import at.linuxio.noteket.logic.count
import at.linuxio.noteket.logic.daysBetween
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
import at.linuxio.noteket.logic.toAsk
import at.linuxio.noteket.logic.WeightUnit
import at.linuxio.noteket.logic.weight
import at.linuxio.noteket.logic.weightChange
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Picture
import kotlinx.datetime.LocalDate

/** What can stand in a report. */
enum class Part(val label: String) {
    QUESTIONS("Questions, with room for the answers"), DETAILS("Details and numbers"), HEALTH("Allergies and conditions"), HABITS("Good to know"), VACCINES("Vaccinations and parasite control"),
    PLANS("Medicine and what is due"), FOOD("Food"), WEIGHT("Weight"), VISITS("Vet visits"), SYMPTOMS("Symptoms and measurements"), DIARY("Notes and care"), CONTACTS("Contacts"),
}

val forVet = setOf(Part.QUESTIONS, Part.DETAILS, Part.HEALTH, Part.VACCINES, Part.PLANS, Part.FOOD, Part.WEIGHT, Part.VISITS, Part.SYMPTOMS)
val forSitter = setOf(Part.DETAILS, Part.HEALTH, Part.HABITS, Part.PLANS, Part.FOOD, Part.CONTACTS)

/** Writes a PDF about one pet. Everything is made on the phone. */
fun writeReport(out: OutputStream, library: Library, pet: Pet, chosen: Set<Part>, from: LocalDate?, today: LocalDate, settings: Settings, photo: Picture?) =
    writePdf(out) { drawReport(it, library, pet, chosen, from, today, settings, photo) }

/** A4 in points. */
const val WIDTH = 595
const val HEIGHT = 842

fun drawReport(pages: Pages, library: Library, pet: Pet, chosen: Set<Part>, from: LocalDate?, today: LocalDate, settings: Settings, photo: Picture?) {
    val paper = Paper(pages, "${pet.name}  ·  noteket  ·  ${today.text()}")
    val imperial = settings.imperial
    val entries = library.entriesOf(pet.id).filter { from == null || it.date >= from }
    fun entries(vararg kinds: Kind) = entries.filter { it.kind in kinds }
    paper.title(pet.name, parts(pet.breed.ifBlank { pet.kindOfAnimal }, pet.sex.takeIf { it != Sex.UNKNOWN }?.label, if (pet.neutered) "neutered" else null, pet.age(today)), photo)
    if (Part.HEALTH in chosen && (pet.allergies.isNotBlank() || pet.conditions.isNotBlank())) {
        if (pet.allergies.isNotBlank()) paper.warning("Allergies", pet.allergies)
        if (pet.conditions.isNotBlank()) paper.warning("Conditions", pet.conditions)
    }
    // what somebody comes for is seen first, and what the vet says can be written beside it
    if (Part.QUESTIONS in chosen) paper.table("Questions", listOf("Question" to 0.45f, "Answer" to 0.55f), library.toAsk(pet.id).map { listOf(it.text, "") }, ROOM)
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
            listOf(parts(food.name, food.brand), diet.perDay?.let { "${number(it, 1)} g a day" }.orEmpty(), parts(diet.meals, diet.verdict?.label, food.note))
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
        val vaccines = library.entriesOf(pet.id).filter { it.kind == Kind.VACCINE }.let { all -> if (from == null) all else all.distinctBy { plain(it.title) } }
        paper.table("Vaccinations", listOf("Against" to 0.34f, "Given" to 0.16f, "Protects until" to 0.18f, "Batch and vet" to 0.32f), vaccines.map {
            listOf(it.heading(), it.date.text(), it.until?.let { day -> day.text() + if (day < today) " (over)" else "" }.orEmpty(), parts(it.batch, library.vet(it.vetId)?.name))
        })
        paper.table("Worms, ticks and fleas", listOf("Against" to 0.34f, "Given" to 0.18f, "Product" to 0.48f), entries(Kind.PARASITE).map { listOf(it.heading(), it.date.text(), parts(it.dose, it.note)) })
    }
    if (Part.WEIGHT in chosen) {
        val all = library.weights(pet.id).filter { from == null || it.date >= from }
        if (all.isNotEmpty()) {
            paper.heading("Weight", if (all.size > 1) 170f else 58f)
            if (all.size > 1) {
                // in the unit it is told in: round numbers beside the chart
                val per = WeightUnit.fitting(all.maxOf { it.value!! }, imperial).grams
                paper.chart(all.map { it.date to it.value!! / per }) { weight(it * per, imperial) }
            }
            paper.rows(listOf("Day" to 0.2f, "Weight" to 0.18f, "Change" to 0.18f, "Notes" to 0.44f), all.withIndex().reversed().map { (i, it) ->
                listOf(it.date.text(), weight(it.value!!, imperial), all.getOrNull(i - 1)?.let { old -> weightChange(it.value - old.value!!, imperial) }.orEmpty(), parts(it.fact(library), it.note))
            })
        }
    }
    if (Part.VISITS in chosen) {
        paper.table("Vet visits", listOf("Day" to 0.16f, "What for" to 0.24f, "Findings" to 0.3f, "Treatment and notes" to 0.3f), entries(Kind.VET).map {
            listOf(it.date.text(), parts(it.heading(), library.vet(it.vetId)?.name), it.diagnosis, parts(it.treatment, it.note))
        })
        paper.table("Asked before", listOf("Day" to 0.16f, "Question" to 0.38f, "Answer" to 0.46f), library.questions.filter { it.petId == pet.id && !it.open && (from == null || it.answered.let { day -> day != null && day >= from }) }.sortedByDescending { it.answered }.map {
            listOf(it.answered?.text().orEmpty(), it.text, it.answer)
        })
    }
    if (Part.SYMPTOMS in chosen) {
        paper.table("Symptoms", listOf("Day" to 0.2f, "What" to 0.28f, "How bad, and until when" to 0.24f, "Notes" to 0.28f), entries(Kind.SYMPTOM, Kind.HEAT).map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), it.fact(library), it.note) })
        for ((measure, some) in entries(Kind.MEASURE).filter { it.value != null }.groupBy { it.measure ?: Measure.OTHER }) {
            paper.table(measure.label, listOf("Day" to 0.24f, "Value" to 0.3f, "Notes" to 0.46f), some.map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), it.note) })
        }
        paper.table("Medicine given", listOf("Day" to 0.24f, "What" to 0.34f, "How much and notes" to 0.42f), entries(Kind.MEDICINE).let { all ->
            // whoever reads it must know that there was more
            all.take(MOST).map { listOf(parts(it.date.text(), it.time?.text(), by = " "), it.heading(), parts(it.dose, it.note)) } +
                if (all.size > MOST) listOf(listOf("", "and ${count(all.size - MOST, "time")} before that", "")) else emptyList()
        })
        paper.table("Appetite", listOf("Day" to 0.2f, "What" to 0.3f, "Notes" to 0.5f), entries(Kind.FOOD).map { listOf(it.date.text(), parts(it.fact(library), it.title), it.note) })
    }
    if (Part.DIARY in chosen) paper.table("Notes and care", listOf("Day" to 0.18f, "What" to 0.32f, "Notes" to 0.5f), entries(Kind.NOTE, Kind.CARE).map { listOf(it.date.text(), it.heading(), it.note) })
    if (Part.CONTACTS in chosen) paper.table("Contacts", listOf("Who" to 0.3f, "Phone" to 0.22f, "Address, hours and notes" to 0.48f), library.vets.sortedByDescending { it.emergency }.map {
        listOf(parts(it.name, it.role, if (it.emergency) "for emergencies" else null), it.phone, parts(it.address.replace("\n", ", "), it.hours.replace("\n", ", "), it.note))
    })
    paper.finish()
}

/** Tablets for every day would fill page after page. */
private const val MOST = 60

/** Three lines by hand, in points. */
private const val ROOM = 58f

/** How much there would be to read, so that nobody sends an empty report. */
fun Library.reportEntries(pet: Pet, from: LocalDate?) = count(entriesOf(pet.id).count { from == null || it.date >= from }, "entry", "entries")

/** A4 pages that fill from top to bottom. All sizes are points. */
private class Paper(private val pages: Pages, private val foot: String) {
    private var page: Sheet? = null
    private var number = 0
    private var y = 0f
    private val sheet get() = page!!

    private val left = 48f
    private val wide = WIDTH - 2 * left
    private val bottom = HEIGHT - 56f

    private fun ink(size: Float, color: Int = TEXT, bold: Boolean = false) = Ink(size, color, bold)

    private fun turn() {
        finishPage()
        number++
        page = pages.start(number)
        y = 48f
    }

    private fun finishPage() {
        val done = page ?: return
        val small = ink(8f, MUTED)
        done.write(foot, left, HEIGHT - 28f, small)
        done.write("$number", WIDTH - left - pen.wide("$number", small), HEIGHT - 28f, small)
        pages.finish()
        page = null
    }

    private fun room(height: Float) {
        if (page == null || y + height > bottom) turn()
    }

    private fun layout(text: String, ink: Ink, width: Float) = pen.block(text, ink, width)
    private fun draw(block: Block, x: Float, top: Float) = sheet.draw(block, x, top)

    fun title(name: String, about: String, photo: Picture?) {
        turn()
        val x = if (photo != null) left + 78f else left
        if (photo != null) sheet.photo(photo, left, y, 64f)
        val width = WIDTH - left - x
        sheet.write(pen.fit(name, ink(26f, ACCENT, true), width), x, y + 28f, ink(26f, ACCENT, true))
        val below = layout(about, ink(11f, MUTED), width)
        draw(below, x, y + 38f)
        y += maxOf(if (photo != null) 72f else 0f, 42f + below.height) + 8f
    }

    /** Never alone at the end of a page: [below] is what must fit under it. */
    fun heading(text: String, below: Float = 58f) {
        room(33f + below)
        y += 12f
        sheet.write(text, left, y + 13f, ink(13.5f, ACCENT, true))
        y += 21f
    }

    fun text(text: String) {
        for (piece in text.split('\n')) {
            // a long text goes on on the next page, line by line
            for (line in layout(piece, ink(10f), wide).lines) {
                val height = line.bottom - line.top
                room(height)
                sheet.write(line.text.trimEnd(), left, y + line.base - line.top, ink(10f))
                y += height
            }
        }
    }

    fun warning(title: String, text: String) {
        val head = layout(title, ink(9.5f, WARN, true), wide - 20f)
        val lines = layout(text, ink(10f, WARN), wide - 20f)
        val height = head.height + lines.height + 16f
        room(height + 8f)
        sheet.box(left, y, wide, height, 8f, WARN_GROUND)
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

    /** Each row has at least the height [least], e.g. to write something into it. */
    fun table(title: String, head: List<Pair<String, Float>>, rows: List<List<String>>, least: Float = 0f) {
        if (rows.isEmpty()) return
        heading(title, maxOf(58f, least + 24f))
        rows(head, rows, least)
    }

    fun rows(head: List<Pair<String, Float>>, rows: List<List<String>>, least: Float = 0f) {
        fun row(cells: List<String>, ink: Ink, least: Float = 0f) {
            val some = cells.mapIndexed { i, text -> layout(text, ink, head[i].second * wide - 8f) }
            fun next() {
                turn()
                if (ink.color == TEXT) row(head.map { it.first }, ink(8.5f, MUTED, true))
            }
            val height = maxOf(some.maxOf { it.height } + 8f, least)
            if (height > bottom - 90f) {
                // longer than a page: it goes on on the next one, line by line
                if (y + 60f > bottom) next()
                val from = IntArray(some.size)
                while (true) {
                    var used = 0f
                    var x = left
                    some.forEachIndexed { i, cell ->
                        val top = cell.lines.getOrNull(from[i])?.top ?: 0f
                        while (true) {
                            val line = cell.lines.getOrNull(from[i])?.takeIf { y + it.bottom - top + 8f <= bottom } ?: break
                            sheet.write(line.text.trimEnd(), x, y + 4f + line.base - top, ink)
                            used = maxOf(used, line.bottom - top)
                            from[i]++
                        }
                        x += head[i].second * wide
                    }
                    y += used + 8f
                    sheet.line(left, y, left + wide, y, 0.6f, LINE)
                    if (some.indices.all { from[it] >= some[it].lines.size }) return
                    next()
                }
            }
            if (y + height > bottom) next()
            var x = left
            sheet.within(left, y, wide, height) {
                some.forEachIndexed { i, cell ->
                    draw(cell, x, y + 4f)
                    x += head[i].second * wide
                }
            }
            y += height
            sheet.line(left, y, left + wide, y, 0.6f, LINE)
        }
        room(maxOf(50f, least + 24f))
        row(head.map { it.first }, ink(8.5f, MUTED, true))
        for (cells in rows) row(cells, ink(9.5f), least)
        y += 4f
    }

    fun chart(points: List<Pair<LocalDate, Double>>, text: (Double) -> String) {
        val height = 130f
        room(height + 30f)
        val scale = scale(points.minOf { it.second }, points.maxOf { it.second }, 3)
        val small = ink(8f, MUTED)
        val x0 = left + scale.ticks.maxOf { pen.wide(text(it), small) } + 8f
        val x1 = left + wide - 6f
        val y0 = y + height
        val span = daysBetween(points.first().first, points.last().first).coerceAtLeast(1).toFloat()
        fun x(day: LocalDate) = x0 + daysBetween(points.first().first, day) / span * (x1 - x0)
        fun y(value: Double) = (y0 - (value - scale.from) / (scale.to - scale.from) * (height - 10f)).toFloat()
        for (tick in scale.ticks) {
            sheet.line(x0, y(tick), x1, y(tick), 0.6f, LINE)
            sheet.write(text(tick), left, y(tick) + 3f, small)
        }
        sheet.curve(points.map { (day, value) -> x(day) to y(value) }, 1.6f, ACCENT)
        if (points.size <= 40) for ((day, value) in points) sheet.dot(x(day), y(value), 2.2f, ACCENT)
        sheet.write(points.first().first.text(), x0, y0 + 13f, small)
        val end = points.last().first.text()
        sheet.write(end, x1 - pen.wide(end, small), y0 + 13f, small)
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

