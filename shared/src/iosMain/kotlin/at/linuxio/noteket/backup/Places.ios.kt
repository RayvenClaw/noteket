@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.backup

import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.Guard
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.toBytes
import at.linuxio.noteket.phone.toData
import kotlin.io.encoding.Base64
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSURL

/**
 * A folder the user has chosen in the app Files. An app may come back to it only with a bookmark, which is what the settings
 * keep. If the phone wants the bookmark written anew, [renew] gets the new one.
 */
class Chosen(private val bookmark: String, private val renew: (String) -> Unit) : Place {
    override val label: String get() = runCatching { reach().lastPathComponent }.getOrNull() ?: "the chosen folder"

    private fun reach(): NSURL = guard.hold {
        open?.let { (mark, url) -> if (mark == bookmark) return@hold url else url.stopAccessingSecurityScopedResource() }
        open = null
        val (url, old) = memScoped {
            val stale = alloc<BooleanVar>()
            val data = runCatching { Base64.decode(bookmark).toData() }.getOrNull()
            val found = data?.let { NSURL.URLByResolvingBookmarkData(it, 0u, null, stale.ptr, null) }
            found to stale.value
        }
        if (url == null) throw IOException("The folder for backups is gone. Choose another one.")
        // it stays open as long as the app runs: what is found in the folder can be read only meanwhile
        if (!url.startAccessingSecurityScopedResource()) throw IOException("The app may not use the folder ${url.lastPathComponent} any more. Choose it again.")
        val mark = if (old) mark(url)?.also(renew) ?: bookmark else bookmark
        open = mark to url
        url
    }

    private fun folder(): Plain {
        val url = reach()
        val folder = File(url.path ?: throw IOException("The folder for backups is gone. Choose another one."))
        // a stick may have been pulled out; making the folder again would put the backup where nobody looks for it
        if (!url.checkResourceIsReachableAndReturnError(null)) throw IOException("The folder $label cannot be reached.")
        return Plain(folder, label)
    }

    override fun list() = folder().list()
    override fun create(name: String) = folder().create(name)
    override fun delete(found: Found) = folder().delete(found)

    companion object {
        private val guard = Guard()
        private var open: Pair<String, NSURL>? = null

        /** Must be called while the folder is open. */
        fun mark(url: NSURL): String? = url.bookmarkDataWithOptions(0u, null, null, null)?.let { Base64.encode(it.toBytes()) }
    }
}
