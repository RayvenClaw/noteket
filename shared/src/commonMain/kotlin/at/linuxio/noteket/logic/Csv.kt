package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library

/** Everything that has happened as a table (RFC 4180), with numbers and days that every program understands. */
fun Library.csv(currency: String): String {
    val head = listOf("date", "time", "pet", "kind", "title", "value", "unit", "score", "dose", "until", "diagnosis", "treatment", "vet", "cost", "currency", "note")
    val lines = entries.sortedWith(compareBy({ it.date }, { it.time }, { it.id })).map {
        listOf(
            it.date, it.time, pet(it.petId)?.name, it.kind.label, it.title, it.value?.let(::digitsOf),
            if (it.value == null) null else if (it.kind == Kind.WEIGHT) "g" else it.measure?.unit, it.score, it.dose, it.until, it.diagnosis, it.treatment, vet(it.vetId)?.name,
            it.cost?.let { c -> pointed(c, digits(currency)) }, if (it.cost == null) null else currency, it.note,
        )
    }
    return (listOf(head) + lines).joinToString("\r\n", "\uFEFF", "\r\n") { line -> line.joinToString(",") { cell(it?.toString().orEmpty()) } }
}

private fun cell(text: String): String {
    // a spreadsheet would run what begins like a formula
    val safe = if (text.isNotEmpty() && text[0] in "=+-@\t\r" && text.toDoubleOrNull() == null) "'$text" else text
    return if (safe.any { it in ",\"\r\n" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}

/** All digits of a number and a point, never "1.0E7". */
internal fun digitsOf(value: Double): String {
    val text = value.toString()
    val sign = if (text.startsWith('-')) "-" else ""
    val (number, power) = text.removePrefix("-").uppercase().split('E').let { it[0] to (it.getOrNull(1)?.toInt() ?: 0) }
    val whole = number.substringBefore('.')
    val part = number.substringAfter('.', "")
    val digits = whole + part
    val at = whole.length + power
    val left = if (at <= 0) "0" else digits.take(at).padEnd(at, '0').trimStart('0').ifEmpty { "0" }
    val right = (if (at <= 0) "0".repeat(-at) + digits else digits.drop(at)).trimEnd('0')
    return sign + if (right.isEmpty()) left else "$left.$right"
}

/** Cents with a point in front of the last [digits]. */
internal fun pointed(units: Long, digits: Int): String {
    if (digits == 0) return "$units"
    val text = "${kotlin.math.abs(units)}".padStart(digits + 1, '0')
    return (if (units < 0) "-" else "") + text.dropLast(digits) + "." + text.takeLast(digits)
}
