package at.linuxio.noteket.logic

import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import java.math.BigDecimal

/** Everything that has happened as a table (RFC 4180), with numbers and days that every program understands. */
fun Library.csv(currency: String): String {
    val head = listOf("date", "time", "pet", "kind", "title", "value", "unit", "score", "dose", "until", "diagnosis", "treatment", "vet", "cost", "currency", "note")
    val lines = entries.sortedWith(compareBy({ it.date }, { it.time }, { it.id })).map {
        listOf(
            it.date, it.time, pet(it.petId)?.name, it.kind.label, it.title, it.value?.let { v -> BigDecimal.valueOf(v).stripTrailingZeros().toPlainString() },
            if (it.value == null) null else if (it.kind == Kind.WEIGHT) "g" else it.measure?.unit, it.score, it.dose, it.until, it.diagnosis, it.treatment, vet(it.vetId)?.name,
            it.cost?.let { c -> BigDecimal.valueOf(c, digits(currency)).toPlainString() }, if (it.cost == null) null else currency, it.note,
        )
    }
    return (listOf(head) + lines).joinToString("\r\n", "\uFEFF", "\r\n") { line -> line.joinToString(",") { cell(it?.toString().orEmpty()) } }
}

private fun cell(text: String): String {
    // a spreadsheet would run what begins like a formula
    val safe = if (text.isNotEmpty() && text[0] in "=+-@\t\r" && text.toDoubleOrNull() == null) "'$text" else text
    return if (safe.any { it in ",\"\r\n" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}
