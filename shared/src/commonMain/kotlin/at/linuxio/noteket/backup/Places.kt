package at.linuxio.noteket.backup

import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.InputStream
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Uri
import at.linuxio.noteket.phone.input
import at.linuxio.noteket.phone.inside
import at.linuxio.noteket.phone.isDirectory
import at.linuxio.noteket.phone.name
import at.linuxio.noteket.phone.output
import at.linuxio.noteket.phone.uri

/** A backup that lies somewhere. */
data class Found(val uri: Uri, val name: String, val size: Long, val modified: Long)

/** A file that is being written. It counts as a backup only after [finish]. */
interface Draft {
    fun output(): OutputStream
    fun input(): InputStream
    fun finish()
    fun discard()
}

/** Where backups go. Everything here may take a while and may fail: a card can be pulled out, a folder deleted. */
interface Place {
    /** How to name it to the user. */
    val label: String
    /** On the same disk as the app itself, so that one can say beforehand whether there is room. */
    val near get() = false
    fun list(): List<Found>
    fun create(name: String): Draft
    fun delete(found: Found)
}

/** An ordinary folder: the one of the app on an iPhone, the one for the copy that is made before a backup is restored, and those of tests. */
class Plain(private val folder: File, override val label: String = folder.name, override val near: Boolean = false) : Place {
    override fun list() = folder.inside().filter { Names.isBackup(it.name) }.map { Found(it.uri(), it.name, it.length(), it.lastModified()) }

    override fun create(name: String): Draft {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("The folder $label cannot be made.")
        // what an interrupted backup has left behind; only our own, another phone may be writing right now
        for (old in folder.inside()) if (old.name.endsWith(PART) && Names.of(old.name.removeSuffix(PART)) == Names.of(name)) old.delete()
        val part = File(folder, name + PART)
        return object : Draft {
            override fun output() = part.output()
            override fun input() = part.input()
            override fun finish() {
                if (!part.renameTo(File(folder, name))) throw IOException("The backup cannot be finished in $label.")
            }
            override fun discard() {
                part.delete()
            }
        }
    }

    override fun delete(found: Found) {
        File(folder, found.name).delete()
    }

    private companion object {
        const val PART = ".part"
    }
}
