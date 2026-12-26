@file:OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)

package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.DialogProperties
import at.linuxio.noteket.backup.Chosen
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.phone.File
import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.Link
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Uri
import at.linuxio.noteket.phone.diskThreads
import at.linuxio.noteket.phone.front
import at.linuxio.noteket.phone.held
import at.linuxio.noteket.phone.onMain
import at.linuxio.noteket.phone.output
import at.linuxio.noteket.phone.reach
import at.linuxio.noteket.phone.toBytes
import at.linuxio.noteket.phone.uri
import at.linuxio.noteket.phone.write
import kotlin.coroutines.resume
import kotlin.uuid.Uuid
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSItemProvider
import platform.Foundation.NSURL
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject

// UIKit only tells its delegate what was chosen, and does not hold on to it: [held] does until then.

private class Documents(private val done: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        held = null
        done(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        held = null
        done(emptyList())
    }
}

private fun show(page: UIDocumentPickerViewController, done: (List<NSURL>) -> Unit) {
    val delegate = Documents(done)
    held = delegate
    page.delegate = delegate
    front()?.presentViewController(page, true, null)
}

/** With [copy] the app gets files of its own; without it only the right to what was chosen. */
private fun choose(type: UTType, copy: Boolean, many: Boolean = false, done: (List<NSURL>) -> Unit) =
    show(UIDocumentPickerViewController(forOpeningContentTypes = listOf(type), asCopy = copy).apply { allowsMultipleSelection = many }, done)

private class Pictures(private val done: (List<NSItemProvider>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        held = null
        done(didFinishPicking.filterIsInstance<PHPickerResult>().map { it.itemProvider })
    }
}

private class Camera(private val done: (UIImage?) -> Unit) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    private fun over(picker: UIImagePickerController, image: UIImage?) {
        picker.dismissViewControllerAnimated(true, null)
        held = null
        done(image)
    }

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) = over(picker, didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)
    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) = over(picker, null)
}

private fun passing(shell: Shell, end: String) = File(File(shell.app.disk.cache, "camera").apply { mkdirs() }, "${Uuid.random()}.$end")

/** The phone lends the picture only while it calls back, so it is copied right there. It may have to be fetched first. */
private suspend fun NSItemProvider.copyTo(place: File): Boolean = suspendCancellableCoroutine { waits ->
    loadFileRepresentationForTypeIdentifier("public.image") { url, _ ->
        waits.resume(url != null && NSFileManager.defaultManager.copyItemAtURL(url, NSURL.fileURLWithPath(place.toString()), null))
    }
}

@Composable
actual fun rememberTaking(many: Boolean, onTaken: (List<Attachment>) -> Unit): Taking {
    val shell = shell
    val taken by rememberUpdatedState(onTaken)
    var busy by remember { mutableIntStateOf(0) }

    /** What was taken before something went wrong is not lost. */
    fun work(take: suspend (MutableList<Attachment>) -> Unit) {
        busy++
        shell.run {
            val all = mutableListOf<Attachment>()
            try {
                take(all)
            } finally {
                busy--
                if (all.isNotEmpty()) taken(all)
            }
        }
    }

    return Taking(
        camera = {
            val source = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
            if (!UIImagePickerController.isSourceTypeAvailable(source)) shell.say("There is no camera on this device.")
            else {
                val delegate = Camera { image ->
                    if (image != null) work { all ->
                        val file = passing(shell, "jpg")
                        try {
                            withContext(diskThreads) { file.output().use { it.write(UIImageJPEGRepresentation(image, 0.95)?.toBytes() ?: throw IOException("This photo cannot be used.")) } }
                            // the camera hands over the picture alone, without its day
                            all += shell.app.files.take(file.uri()).copy(day = LocalDate.now())
                        } finally {
                            file.delete()
                        }
                    }
                }
                held = delegate
                front()?.presentViewController(UIImagePickerController().apply { sourceType = source; this.delegate = delegate }, true, null)
            }
        },
        pictures = {
            val delegate = Pictures { some ->
                if (some.isNotEmpty()) work { all ->
                    for (one in some) {
                        val file = passing(shell, "picture")
                        try {
                            if (!one.copyTo(file)) throw IOException("The phone did not hand over the picture.")
                            all += shell.app.files.take(file.uri())
                        } finally {
                            file.delete()
                        }
                    }
                }
            }
            held = delegate
            val how = PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter; selectionLimit = if (many) 20 else 1 }
            front()?.presentViewController(PHPickerViewController(how).apply { this.delegate = delegate }, true, null)
        },
        document = { choose(UTTypePDF, copy = true, many = true) { some -> if (some.isNotEmpty()) work { all -> for (one in some) all += shell.app.files.take(Link(one)) } } },
        busy = busy > 0,
    )
}

@Composable
actual fun rememberBackupChooser(onChosen: (Uri) -> Unit): () -> Unit {
    val chosen by rememberUpdatedState(onChosen)
    return { choose(UTTypeItem, copy = true) { some -> some.firstOrNull()?.let { chosen(Link(it)) } } }
}

@Composable
actual fun rememberFolderChooser(onChosen: (String) -> Unit): () -> Unit {
    val shell = shell
    val chosen by rememberUpdatedState(onChosen)
    return {
        choose(UTTypeFolder, copy = false) { some ->
            some.firstOrNull()?.let { url ->
                // nothing leaves the phone, also not by mistake
                if (NSFileManager.defaultManager.isUbiquitousItemAtURL(url)) shell.say("This folder lies in iCloud. Choose one on this phone or on a stick.")
                else url.reach { Chosen.mark(url) }?.let { chosen(it) } ?: shell.say("This folder cannot be used. Choose another one.")
            }
        }
    }
}

@Composable
actual fun rememberSaver(mime: String, write: suspend (OutputStream) -> Unit): (String) -> Unit {
    val shell = shell
    val content by rememberUpdatedState(write)
    return { name ->
        shell.run {
            val file = File(File(shell.app.disk.cache, "share").apply { mkdirs() }, name.replace('/', '-').replace(':', '-'))
            val out = withContext(diskThreads) { file.output() }
            try {
                content(out)
            } finally {
                withContext(diskThreads) { out.close() }
            }
            show(UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(file.toString())), asCopy = true)) { some ->
                file.delete()
                if (some.isNotEmpty()) shell.say("Saved")
            }
        }
    }
}

@Composable
actual fun rememberNotificationAsk(onAnswer: (Boolean) -> Unit): () -> Unit {
    val answer by rememberUpdatedState(onAnswer)
    return {
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { ok, _ -> onMain { answer(ok) } }
    }
}

@Composable
actual fun rememberOpener(): (title: String, done: () -> Unit) -> Unit = remember {
    { title, done -> LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, title) { ok, _ -> if (ok) onMain(done) } }
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)

@Composable
actual fun BackGesture(enabled: Boolean, onMove: suspend (Float) -> Unit, onBack: () -> Unit, onStay: () -> Unit) = PredictiveBackHandler(enabled) { gesture ->
    try {
        gesture.collect { onMove(it.progress) }
        onBack()
    } catch (e: CancellationException) {
        onStay()
        throw e
    }
}

actual val wholeScreen = DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)

/** The window of the app knows it already, see [at.linuxio.noteket.IosApp.dress]. */
@Composable
actual fun DialogBars(dark: Boolean) = Unit

actual val typing: Boolean @Composable get() = WindowInsets.ime.getBottom(LocalDensity.current) > 0
