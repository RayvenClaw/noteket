@file:UseSerializers(MomentSerializer::class)

package at.linuxio.noteket.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
class Trash(context: Context) {
    private val folder = File(context.filesDir, "trash")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    // read by whoever asks first, which is the app when it clears up in the background
    private val _all by lazy { MutableStateFlow(read()) }
    /** Newest first. */
    val all: StateFlow<List<Gone>> by lazy { _all.asStateFlow() }

    private fun read(): List<Gone> = folder.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { file ->
        runCatching { json.decodeFromString<Gone>(file.readText()) }.onFailure { Log.w("noteket", "cannot read ${file.name}", it) }.getOrNull()
    }.sortedByDescending { it.at }

    /** Before it is deleted: if this fails, nothing is. */
    @Synchronized
    fun keep(title: String, what: Library, now: LocalDateTime = LocalDateTime.now()): Gone {
        // what is there already is read before the new one lies among it
        val before = _all.value
        val gone = Gone(java.util.UUID.randomUUID().toString(), now, title, what)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("There is no room to keep what is deleted.")
        val part = File(folder, "${gone.id}.part")
        part.writeText(json.encodeToString(gone))
        if (!part.renameTo(File(folder, "${gone.id}.json"))) throw IOException("There is no room to keep what is deleted.")
        _all.value = (before + gone).sortedByDescending { it.at }
        return gone
    }

    @Synchronized
    fun drop(id: String) {
        File(folder, "$id.json").delete()
        _all.value = _all.value.filter { it.id != id }
    }

    @Synchronized
    fun empty() {
        folder.deleteRecursively()
        _all.value = emptyList()
    }

    fun clean(now: LocalDateTime = LocalDateTime.now()) = _all.value.filter { it.at < now.minusDays(DAYS) }.forEach { drop(it.id) }

    fun fileNames(): Set<String> = _all.value.flatMapTo(HashSet()) { it.what.fileNames() }

    companion object {
        const val DAYS = 30L
    }
}
