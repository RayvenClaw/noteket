package at.linuxio.noteket

import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.*
import at.linuxio.noteket.logic.*
import kotlin.random.Random
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** How often the app is right, with made-up pets that are the same in every run. It prints the shares, so that two versions can be compared. */
@RunWith(AndroidJUnit4::class)
class SmartTest {
    private val start = LocalDate(2025, 1, 1)

    private fun share(name: String, n: Int, of: Int) = (100.0 * n / of).also { println("SMART %-58s %5.1f %%  (%d of %d)".format(name, it, n, of)) }

    /** Weighed every one to five weeks for [days]; the scale is wrong by 1 %, and once in thirty times the pet does not hold still. */
    private fun weighed(random: java.util.Random, days: Int, true_: (Int) -> Double): List<Entry> {
        val all = mutableListOf<Entry>()
        var day = 0
        while (day <= days) {
            val restless = if (random.nextInt(30) == 0) 1.06 + random.nextDouble() * 0.08 else 1.0
            all += Entry(all.size + 1L, 1, Kind.WEIGHT, start.plusDays(day), value = true_(day) * (1 + random.nextGaussian() * 0.01) * restless)
            day += 7 + random.nextInt(28)
        }
        return all
    }

    /** At which of its weighings a pet was said to have lost weight. */
    private fun told(all: List<Entry>): List<Boolean> {
        val pet = Pet(1, "Mimi", Species.CAT)
        return all.indices.map { i -> Library(listOf(pet), all.take(i + 1)).trend(pet, all[i].date)?.concern?.startsWith("Lost") == true }
    }

    @Test fun `weight loss is noticed, and a healthy pet is left alone`() {
        val random = java.util.Random(1)
        val n = 1000
        val healthy = (1..n).map { told(weighed(random, 500) { 4000.0 }) }
        val alarms = share("healthy pets, weighings with a false warning", healthy.sumOf { all -> all.count { it } }, healthy.sumOf { it.size })
        // 11 % in a year, after half a year in which nothing was wrong
        val slow = share("pets that lose 11 % in a year, noticed within it", (1..n).count { told(weighed(random, 545) { 4000.0 * (1 - 0.11 * (it - 180).coerceAtLeast(0) / 365) }).last() }, n)
        val fast = share("pets that lose 12 % in six weeks, noticed at the end", (1..n).count { told(weighed(random, 222) { 4000.0 * (1 - 0.12 * (it - 180).coerceAtLeast(0) / 42) }).last() }, n)
        assertTrue("$alarms $slow $fast", alarms < 2 && slow > 75 && fast > 80)
    }

    @Test fun `a slip in a weight is asked about, and growing is not`() {
        val random = Random(2)
        val cat = Pet(1, "Mimi", Species.CAT, birthday = start.minusYears(5))
        val before = Entry(1, 1, Kind.WEIGHT, start, value = 4500.0)
        fun asked(pet: Pet, grams: Double) = pet.unlikely(grams, start.plusDays(30), before)
        val slips = listOf(45_000.0, 450.0, 4_500_000.0, 4.5, 5400.0 * 10, 4500 * 2.2046)
        assertEquals(slips.size, slips.count { asked(cat, it) })
        assertEquals(0, (1..1000).count { asked(cat, 4500 * (0.8 + random.nextDouble() * 0.45)) })
        // a puppy weighs twice as much a month later, but not ten times
        val puppy = Pet(2, "Rex", birthday = start.minusDays(70))
        assertTrue(!asked(puppy, 9000.0) && asked(puppy, 45_000.0) && !asked(Pet(3, "Found"), 9000.0))
    }

    @Test fun `words with a slip find what was meant, and nonsense finds nothing`() {
        val titles = Kind.entries.flatMap { kind -> Species.entries.flatMap { presets(kind, it) } }.distinct()
        val library = Library(listOf(Pet(1, "Mimi", Species.CAT)), titles.mapIndexed { i, title -> Entry(i + 1L, 1, Kind.CARE, start, title = title) })
        val index = SearchIndex(library)
        val typed = mapOf(
            "vomitting" to "Vomiting", "vomting" to "Vomiting", "diarrhea" to "Diarrhoea", "diarhoea" to "Diarrhoea", "diarrheoa" to "Diarrhoea", "limpping" to "Limping", "itchin" to "Itching", "ithcing" to "Itching",
            "cougHing" to "Coughing", "couhging" to "Coughing", "siezure" to "Seizure", "seizur" to "Seizure", "seisure" to "Seizure", "wuond" to "Wound", "leukemia" to "Leukaemia", "leukimia" to "Leukaemia",
            "rabbies" to "Rabies", "rabis" to "Rabies", "distempr" to "Distemper, hepatitis, parvo", "leptospirosus" to "Leptospirosis", "leptosprosis" to "Leptospirosis", "myxomatosus" to "Myxomatosis and RHD",
            "panleucopenia" to "Panleukopenia and cat flu", "accesories" to "Accessories", "insurence" to "Insurance", "insurnace" to "Insurance", "operaton" to "Operation", "vaccinaton" to "Vaccination", "nials" to "Nails",
            "brusing" to "Brushing", "teetj" to "Teeth", "influenca" to "Influenza", "tetanis" to "Tetanus", "tick bitte" to "Tick bite", "terarium" to "Terrarium", "hepatits" to "Distemper, hepatitis, parvo",
        )
        val right = share("words with a slip that find what was meant", typed.count { (word, title) -> index.find(word).entries.let { all -> all.size in 1..5 && all.any { it.title == title } } }, typed.size)
        val nonsense = listOf("zzzz", "qwertz", "helicopter", "invoice", "xylophone", "12345", "football", "chocolate", "mortgage", "keyboard")
        val wrong = share("words about something else that find something", nonsense.count { !index.find(it).nothing }, nonsense.size)
        assertTrue("$right $wrong", right >= 90 && wrong == 0.0)
        // what is there is found as it always was
        for (title in titles) assertTrue(index.find(title).let { all -> all.instead.isEmpty() && all.entries.any { it.title == title } })
        assertEquals(mapOf("vomitting" to listOf("vomiting")), index.find("mimi vomitting").instead)
    }

    @Test fun `the next title is among the first that are offered`() {
        // two cats, each with medicines of its own that change every few months, and care that stays the same
        val random = Random(3)
        val pets = listOf(Pet(1, "Mimi", Species.CAT), Pet(2, "Leo", Species.CAT))
        val medicines = listOf("Metacam", "Amoxicillin", "Fortekor", "Thyronorm", "Prednisolone", "Cerenia", "Semintra", "Eye drops")
        val now = mutableMapOf(1L to medicines[0], 2L to medicines[1])
        val entries = ArrayDeque<Entry>()
        var first = 0
        var three = 0
        var all = 0
        for (day in 0 until 900) for (pet in pets) {
            if (random.nextInt(120) == 0) now[pet.id] = medicines.random(random)
            if (random.nextInt(3) > 0) continue
            val title = if (random.nextInt(10) == 0) medicines.random(random) else now.getValue(pet.id)
            if (day > 90) {
                val offered = Library(pets, entries.toList()).suggestions(Kind.MEDICINE, Species.CAT, pet.id, start.plusDays(day))
                all++
                if (offered.firstOrNull() == title) first++
                if (title in offered.take(3)) three++
            }
            entries.addFirst(Entry(entries.size + 1L, pet.id, Kind.MEDICINE, start.plusDays(day), title = title))
        }
        val best = share("the medicine given is the first one offered", first, all)
        val some = share("the medicine given is among the first three", three, all)
        assertTrue("$best $some", best > 60 && some > 80)
    }
}
