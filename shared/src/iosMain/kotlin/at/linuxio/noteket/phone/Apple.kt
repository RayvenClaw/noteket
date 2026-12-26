@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.phone

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

// Small bridges between Kotlin and Apple's libraries.

fun onMain(work: () -> Unit) = dispatch_async(dispatch_get_main_queue(), work)

fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { all -> if (all.isNotEmpty()) all.usePinned { memcpy(it.addressOf(0), bytes, length) } }

@OptIn(kotlinx.cinterop.BetaInteropApi::class)
fun ByteArray.toData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

/** A constant of one of the libraries that are written in C. */
val CFStringRef?.word: String get() = CFBridgingRelease(CFRetain(this)) as String

/** Lends [thing] to a function in C. */
fun <T> lend(thing: Any, work: (CFTypeRef?) -> T): T {
    val lent = CFBridgingRetain(thing)
    try {
        return work(lent)
    } finally {
        CFRelease(lent)
    }
}

/** A file from outside of the app may be read only between these two calls. */
fun <T> NSURL.reach(work: () -> T): T {
    val lent = startAccessingSecurityScopedResource()
    try {
        return work()
    } finally {
        if (lent) stopAccessingSecurityScopedResource()
    }
}

/** The page on top, over which another one can be shown. */
fun front(): UIViewController? {
    val windows = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().flatMap { it.windows.map { window -> window as UIWindow } }
    var top = (windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull())?.rootViewController
    while (true) top = top?.presentedViewController ?: return top
}
