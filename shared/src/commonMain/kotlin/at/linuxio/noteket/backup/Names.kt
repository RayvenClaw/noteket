package at.linuxio.noteket.backup

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.minus
import kotlinx.datetime.yearMonth

/**
 * "noteket-7f3a-2026-12-25-0453.zip": the four characters are this installation's. Two phones can write into the same folder
 * without deleting each other's backups. An encrypted one ends in ".noteket".
 */
object Names {
    private val pattern = Regex("noteket-([0-9a-f]{4})-(\\d{4}-\\d{2}-\\d{2}-\\d{4})(?: \\(\\d+\\))?\\.(zip|noteket)")
    private val time = LocalDateTime.Format { year(); char('-'); monthNumber(); char('-'); day(); char('-'); hour(); minute() }

    fun make(phone: String, at: LocalDateTime, encrypted: Boolean) = "noteket-$phone-${at.format(time)}.${if (encrypted) "noteket" else "zip"}"
    fun isBackup(name: String) = pattern.matches(name)
    fun of(name: String): String? = pattern.matchEntire(name)?.groupValues?.get(1)
    fun at(name: String): LocalDateTime? = pattern.matchEntire(name)?.let { runCatching { LocalDateTime.parse(it.groupValues[2], time) }.getOrNull() }
    fun mime(name: String) = if (name.endsWith(".zip")) "application/zip" else "application/octet-stream"

    /**
     * Which backups can go: all of this phone but the newest [keep], and the last one of each of the three months before this
     * one. So a mistake that is noticed only weeks later can still be undone.
     */
    fun outdated(names: List<String>, phone: String, keep: Int, now: LocalDateTime): List<String> {
        val own = names.filter { of(it) == phone }.mapNotNull { name -> at(name)?.let { name to it } }.sortedByDescending { it.second }
        val stay = own.take(keep.coerceAtLeast(1)).map { it.first }.toMutableSet()
        val month = now.date.yearMonth
        for (back in 1L..3L) own.firstOrNull { it.second.date.yearMonth == month.minus(back, DateTimeUnit.MONTH) }?.let { stay += it.first }
        return own.map { it.first }.filter { it !in stay }
    }
}
