package at.linuxio.noteket.backup

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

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
    fun list(): List<Found>
    fun create(name: String): Draft
    fun delete(found: Found)
}

private fun ContentResolver.output(uri: Uri) = openOutputStream(uri, "w") ?: throw IOException("The backup file cannot be written.")
private fun ContentResolver.input(uri: Uri) = openInputStream(uri) ?: throw IOException("The backup file cannot be read.")

/**
 * Download/noteket: needs neither a permission nor a choice, so there are backups from the first day on, and they stay when
 * the app is uninstalled. The app sees only the files it has written itself there.
 */
class Downloads(context: Context) : Place {
    private val resolver = context.contentResolver
    private val table = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val path = "${Environment.DIRECTORY_DOWNLOADS}/noteket/"

    override val label = "Download/noteket"

    override fun list(): List<Found> {
        val columns = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_MODIFIED)
        val all = mutableListOf<Found>()
        resolver.query(table, columns, "${MediaStore.Downloads.RELATIVE_PATH} = ?", arrayOf(path), null)?.use {
            while (it.moveToNext()) {
                all += Found(Uri.withAppendedPath(table, it.getLong(0).toString()), it.getString(1).orEmpty(), it.getLong(2), it.getLong(3) * 1000)
            }
        } ?: throw IOException("The folder $label cannot be read.")
        return all.filter { Names.isBackup(it.name) }
    }

    override fun create(name: String): Draft {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, Names.mime(name))
            put(MediaStore.Downloads.RELATIVE_PATH, path)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(table, values) ?: throw IOException("No file can be made in $label.")
        return object : Draft {
            override fun output() = resolver.output(uri)
            override fun input() = resolver.input(uri)
            override fun finish() {
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                if (resolver.update(uri, done, null, null) != 1) throw IOException("The backup cannot be finished in $label.")
            }
            override fun discard() {
                runCatching { resolver.delete(uri, null, null) }
            }
        }
    }

    override fun delete(found: Found) {
        resolver.delete(found.uri, null, null)
    }
}

/** A folder the user has chosen, e.g. on a memory card, or one that Syncthing copies to a computer. */
class Tree(context: Context, private val tree: Uri) : Place {
    private val resolver = context.contentResolver
    private val root = DocumentsContract.getTreeDocumentId(tree)
    private val folder = DocumentsContract.buildDocumentUriUsingTree(tree, root)

    // "primary:Documents/Pets" -> "Documents/Pets"
    override val label: String = root.substringAfter(':').ifEmpty { "the chosen folder" }

    private data class Child(val id: String, val name: String, val size: Long, val modified: Long)

    private fun children(): List<Child> {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        val all = mutableListOf<Child>()
        try {
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, root), columns, null, null, null)?.use {
                while (it.moveToNext()) all += Child(it.getString(0), it.getString(1).orEmpty(), it.getLong(2), it.getLong(3))
            } ?: throw IOException("The folder $label cannot be read.")
        } catch (e: SecurityException) {
            throw IOException("The app may not use the folder $label any more. Choose it again.", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("The folder $label is gone. Choose another one.", e)
        }
        return all
    }

    override fun list() = children().filter { Names.isBackup(it.name) }
        .map { Found(DocumentsContract.buildDocumentUriUsingTree(tree, it.id), it.name, it.size, it.modified) }

    override fun create(name: String): Draft {
        // what an interrupted backup has left behind; only our own, another phone may be writing right now
        for (child in children()) if (child.name.endsWith(PART) && Names.of(child.name.removeSuffix(PART)) == Names.of(name)) {
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, child.id)) }
        }
        // a type nobody knows, so that no other extension is appended to the name
        var uri = try {
            DocumentsContract.createDocument(resolver, folder, "application/octet-stream", name + PART)
        } catch (e: SecurityException) {
            throw IOException("The app may not write to the folder $label.", e)
        } ?: throw IOException("No file can be made in $label.")
        return object : Draft {
            override fun output() = resolver.output(uri)
            override fun input() = resolver.input(uri)
            override fun finish() {
                val renamed = DocumentsContract.renameDocument(resolver, uri, name)
                if (renamed != null) uri = renamed
                if (children().none { it.name == name }) throw IOException("The backup cannot be finished in $label.")
            }
            override fun discard() {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            }
        }
    }

    override fun delete(found: Found) {
        DocumentsContract.deleteDocument(resolver, found.uri)
    }

    private companion object {
        const val PART = ".part"
    }
}

/** An ordinary folder: for tests, and for the copy that is made before a backup is restored. */
class Plain(private val folder: File) : Place {
    override val label: String = folder.name
    override fun list() = folder.listFiles().orEmpty().filter { Names.isBackup(it.name) }.map { Found(Uri.fromFile(it), it.name, it.length(), it.lastModified()) }

    override fun create(name: String): Draft {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("The folder $label cannot be made.")
        val part = File(folder, "$name.part")
        return object : Draft {
            override fun output() = part.outputStream()
            override fun input() = part.inputStream()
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
}
