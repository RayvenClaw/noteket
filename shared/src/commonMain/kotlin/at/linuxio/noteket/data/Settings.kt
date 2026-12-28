@file:UseSerializers(ClockSerializer::class)

package at.linuxio.noteket.data

import at.linuxio.noteket.logic.of
import at.linuxio.noteket.phone.Guard
import at.linuxio.noteket.phone.Notebook
import at.linuxio.noteket.phone.currencyOf
import at.linuxio.noteket.phone.phoneLocale
import at.linuxio.noteket.phone.region
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalTime
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json

enum class Theme(val label: String) {
    SYSTEM("Like the phone"), LIGHT("Light"), DARK("Dark");

    fun dark(phone: Boolean) = this == DARK || this == SYSTEM && phone
}

enum class BackupEvery(val label: String, val hours: Long) { NEVER("Never", 0), DAY("Daily", 24), WEEK("Weekly", 7 * 24) }

/** The page the app opens with. */
enum class Start(val label: String) { HOME("Home"), DIARY("Diary"), PLANNER("Planner"), PETS("Pets") }

/** What the start page is made of, between what is always on top of it and the latest entries. */
enum class HomePart(val label: String) { PETS("Pets"), TODAY("To do today"), LOW("Running low"), WEIGHT("Weight"), COMING("Coming up") }

/** What can be chosen. It is part of a backup, except for what belongs to this phone only ([backupFolder]). */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Settings(
    val theme: Theme = Theme.SYSTEM,
    val hue: Int = 0,
    // these two follow the phone at first, so a backup must name them always: the next phone may be from another country
    @EncodeDefault val imperial: Boolean = phoneLocale().region in setOf("US", "LR", "MM"),
    @EncodeDefault val currency: String = currencyOf(phoneLocale()) ?: "EUR",
    /** When the phone tells about things that have no time of their own. */
    val remindAt: LocalTime = LocalTime.of(9, 0),
    val birthdays: Boolean = true,
    val backupEvery: BackupEvery = BackupEvery.DAY,
    val backupKeep: Int = 5,
    /** The folder chosen for backups; null: where they go by themselves. */
    val backupFolder: String? = null,
    val start: Start = Start.HOME,
    /** Entries in lists without pictures and notes. */
    val compact: Boolean = false,
    /** What the start page shows besides the pets and what is to be done today. */
    val homeFood: Boolean = true,
    val homeWeight: Boolean = true,
    val homeComing: Boolean = true,
    val homeLately: Boolean = true,
    /** The names of [HomePart] in the order they were put into; empty as long as nobody has. */
    val homeOrder: List<String> = emptyList(),
)

/** All parts of the start page in their order. One that came with a newer version stands at the end. */
fun Settings.homeParts(): List<HomePart> = homeOrder.mapNotNull { name -> HomePart.entries.firstOrNull { it.name == name } }.distinct().let { it + (HomePart.entries - it.toSet()) }

/** What the app has to remember about itself on this phone. Never part of a backup. */
@Serializable
data class Memory(
    /** Milliseconds; when something was changed last, and which state the last good backup holds. */
    val changed: Long = 0,
    val backedUp: Long = 0,
    val backupAt: Long = 0,
    val backupName: String = "",
    val backupSize: Long = 0,
    /** Since when, and why, backups do not work; empty if they do. */
    val backupError: String = "",
    val backupErrorSince: Long = 0,
    /** Up to when everything that was due has been told; epoch seconds of the local time. */
    val toldUntil: Long = 0,
    /** Reminders that were put off, by their plan, and until when; milliseconds. A phone that is switched off forgets its alarms. */
    val later: Map<Long, Long> = emptyMap(),
    /** The key for encrypted backups, itself encrypted by one that never leaves the phone's key store. */
    val sealedKey: String = "",
    /** The app opens only with finger, face or PIN. */
    val lock: Boolean = false,
    /** So many seconds after it was left. */
    val lockAfter: Int = 30,
    /** No screenshots, and nothing to see in the list of recent apps. */
    val secure: Boolean = false,
    /** The word about backups that lie on this phone only was read. */
    val hintRead: Boolean = false,
    /** Four characters that tell this installation's backups from those of others. */
    val phone: String = "",
)

/** One file with everything that is not in the database. */
class Store(private val file: Notebook) {
    private val guard = Guard()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    private inline fun <reified T> read(name: String, default: T): T =
        file.read(name)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default

    private val _settings = MutableStateFlow(read("settings", Settings()))
    val settings: StateFlow<Settings> = _settings.asStateFlow()
    private val _memory = MutableStateFlow(read("memory", Memory()))
    val memory: StateFlow<Memory> = _memory.asStateFlow()

    /** Made up on the first start. */
    val phone: String
        get() = memory.value.phone.ifEmpty {
            memory { if (it.phone.isEmpty()) it.copy(phone = Random.nextInt(0x10000).toString(16).padStart(4, '0')) else it }
            memory.value.phone
        }

    fun settings(change: (Settings) -> Settings) = guard.hold {
        val new = change(_settings.value)
        file.write("settings", json.encodeToString(new))
        _settings.value = new
    }

    fun memory(change: (Memory) -> Memory) = guard.hold {
        val new = change(_memory.value)
        file.write("memory", json.encodeToString(new))
        _memory.value = new
    }
}
