@file:UseSerializers(MomentSerializer::class)

package at.linuxio.noteket.data

import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.Guard
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.deleteAll
import at.linuxio.noteket.phone.inside
import at.linuxio.noteket.phone.isDirectory
import at.linuxio.noteket.phone.name
import at.linuxio.noteket.phone.output
import at.linuxio.noteket.phone.text
import at.linuxio.noteket.phone.warn
import at.linuxio.noteket.phone.write
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

object MomentSerializer : KSerializer<LocalDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("Moment", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDateTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}

/** Something that was deleted, with all that went with it. */
@Serializable
data class Gone(val id: String, val at: LocalDateTime, val title: String, val what: Library)

/**
 * What was deleted in the last [DAYS] days, each as a file of its own. "Undo" is there for some seconds only, and a finger
 * on the wrong bin is noticed later than that. The pictures stay as long as something here names them.
 */
class Trash(files: File) {
    private val folder = File(files, "trash")
    private val guard = Guard()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    // read by whoever asks first, which is the app when it clears up in the background
    private val _all by lazy { MutableStateFlow(read()) }
    /** Newest first. */
    val all: StateFlow<List<Gone>> by lazy { _all.asStateFlow() }

    private fun read(): List<Gone> = folder.inside().filter { it.name.endsWith(".json") }.mapNotNull { file ->
        runCatching { json.decodeFromString<Gone>(file.text()) }.onFailure { warn("cannot read ${file.name}", it) }.getOrNull()
    }.sortedByDescending { it.at }

    /** Before it is deleted: if this fails, nothing is. */
    fun keep(title: String, what: Library, now: LocalDateTime = LocalDateTime.now()): Gone = guard.hold {
        // what is there already is read before the new one lies among it
        val before = _all.value
        val gone = Gone(Uuid.random().toString(), now, title, what)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("There is no room to keep what is deleted.")
        val part = File(folder, "${gone.id}.part")
        part.output().use { it.write(json.encodeToString(gone).encodeToByteArray()) }
        if (!part.renameTo(File(folder, "${gone.id}.json"))) throw IOException("There is no room to keep what is deleted.")
        _all.value = (before + gone).sortedByDescending { it.at }
        gone
    }

    fun drop(id: String) = guard.hold {
        File(folder, "$id.json").delete()
        _all.value = _all.value.filter { it.id != id }
    }

    fun empty() = guard.hold {
        folder.deleteAll()
        _all.value = emptyList()
    }

    fun clean(now: LocalDateTime = LocalDateTime.now()) = _all.value.filter { it.at < now.minusDays(DAYS) }.forEach { drop(it.id) }

    fun fileNames(): Set<String> = _all.value.flatMapTo(HashSet()) { it.what.fileNames() }

    companion object {
        const val DAYS = 30L
    }
}
