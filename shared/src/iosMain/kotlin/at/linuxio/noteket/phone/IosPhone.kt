@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.phone

import at.linuxio.noteket.data.Plan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toNSDate
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKitUI.EKEventEditViewAction
import platform.EventKitUI.EKEventEditViewController
import platform.EventKitUI.EKEventEditViewDelegateProtocol
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSCharacterSet
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.URLQueryAllowedCharacterSet
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.stringByAddingPercentEncodingWithAllowedCharacters
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIPasteboard
import platform.UIKit.popoverPresentationController
import platform.darwin.NSObject

private fun folder(which: NSSearchPathDirectory) = File(NSSearchPathForDirectoriesInDomains(which, NSUserDomainMask, true).first() as String)

/** Neither iCloud's backup of the phone nor that of a computer gets anything from there. */
private fun File.private() = apply {
    mkdirs()
    if (!NSURL.fileURLWithPath(at).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)) warn("cannot keep $name out of the phone's backup")
}

class IosDisk : Disk {
    override val files = folder(NSApplicationSupportDirectory).private()
    override val cache = folder(NSCachesDirectory).apply { mkdirs() }
    /** What the app Files shows of this app. */
    val shown = folder(NSDocumentDirectory).private()

    override fun free(): Long = (NSFileManager.defaultManager.attributesOfFileSystemForPath(files.at, null)?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0

    override fun open(uri: Uri): InputStream {
        val url = uri.url
        val lent = url.startAccessingSecurityScopedResource()
        fun over() { if (lent) url.stopAccessingSecurityScopedResource() }
        val from = try {
            File(url.path ?: throw IOException("This file cannot be opened.")).input()
        } catch (e: IOException) {
            over()
            throw e
        }
        return object : InputStream() {
            private var open = true
            override fun read() = from.read()
            override fun read(b: ByteArray, off: Int, len: Int) = from.read(b, off, len)
            override fun close() {
                from.close()
                if (open) over()
                open = false
            }
        }
    }

    override fun called(uri: Uri): String = uri.url.lastPathComponent.orEmpty()
}

/** Each text is a file, so that nothing of the app lies where a backup of the phone would take it along. */
class Notes(private val folder: File) : Notebook {
    override fun read(name: String): String? = File(folder, "$name.json").takeIf { it.isFile }?.let { runCatching { it.text() }.getOrNull() }

    override fun write(name: String, text: String) {
        val part = File(folder, "$name.part")
        try {
            part.output().use { it.write(text.encodeToByteArray()) }
            if (!part.renameTo(File(folder, "$name.json"))) throw IOException("The settings cannot be written.")
        } catch (e: IOException) {
            // Android does not say so either; it holds until the app is closed
            warn("cannot write $name", e)
        }
    }
}

/** Nobody else holds on to what UIKit only tells something. */
internal var held: Any? = null

class IosPhone : Phone {
    private val app get() = UIApplication.sharedApplication

    private fun open(address: String): Boolean {
        val url = NSURL.URLWithString(address) ?: return false
        if (!app.canOpenURL(url)) return false
        app.openURL(url, emptyMap<Any?, Any>(), null)
        return true
    }

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun code(text: String): String {
        // these mean something in an address
        val fine = NSCharacterSet.URLQueryAllowedCharacterSet
        return (text as NSString).stringByAddingPercentEncodingWithAllowedCharacters(fine).orEmpty().replace("&", "%26").replace("+", "%2B").replace("=", "%3D").replace("?", "%3F").replace("#", "%23")
    }

    override fun call(number: String) = open("tel:${number.filter { it.isDigit() || it in "+*," }}")
    override fun map(address: String) = open("maps://?q=${code(address)}")
    override fun mail(address: String) = open("mailto:${code(address)}")
    override fun web(address: String) = open(address)

    override fun calendar(title: String, plan: Plan, place: String): Boolean {
        val top = front() ?: return false
        val store = EKEventStore()
        val zone = TimeZone.currentSystemDefault()
        val event = EKEvent.eventWithEventStore(store)
        event.title = title
        event.location = place.ifBlank { null }
        event.notes = plan.note.ifBlank { null }
        event.allDay = plan.dueTime == null
        val start = LocalDateTime(plan.due, plan.dueTime ?: LocalTime(0, 0)).toInstant(zone).toNSDate()
        event.startDate = start
        event.endDate = if (plan.dueTime == null) start else start.dateByAddingTimeInterval(30.0 * 60)
        val page = EKEventEditViewController()
        page.eventStore = store
        page.event = event
        val over = object : NSObject(), EKEventEditViewDelegateProtocol {
            override fun eventEditViewController(controller: EKEventEditViewController, didCompleteWithAction: EKEventEditViewAction) {
                controller.dismissViewControllerAnimated(true, null)
                held = null
            }
        }
        held = over
        page.editViewDelegate = over
        top.presentViewController(page, true, null)
        return true
    }

    override fun share(files: List<File>, name: String?): Boolean {
        val top = front() ?: return false
        val page = UIActivityViewController(files.map { NSURL.fileURLWithPath(it.at) }, null)
        // on an iPad it hangs on something
        page.popoverPresentationController?.let {
            it.sourceView = top.view
            it.sourceRect = top.view.bounds.useContents { platform.CoreGraphics.CGRectMake(size.width / 2, size.height - 40, 1.0, 1.0) }
        }
        top.presentViewController(page, true, null)
        return true
    }

    override fun copy(name: String, text: String): Boolean {
        UIPasteboard.generalPasteboard.string = text
        return false
    }

    override fun notificationSettings() = open(UIApplicationOpenNotificationSettingsURLString)
    /** There is no way to the page for the code itself. */
    override fun lockSettings() = open(UIApplicationOpenSettingsURLString)
}
