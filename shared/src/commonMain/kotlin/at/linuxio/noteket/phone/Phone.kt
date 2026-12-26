package at.linuxio.noteket.phone

import androidx.compose.ui.graphics.ImageBitmap
import at.linuxio.noteket.data.Plan
import kotlinx.datetime.LocalDate

/** A picture in the memory. */
expect class Picture

expect val Picture.wide: Int
expect val Picture.high: Int
/** Bytes. */
expect val Picture.weight: Int
/** To be drawn. */
expect fun Picture.image(): ImageBitmap
expect fun Picture.part(x: Int, y: Int, width: Int, height: Int): Picture

class Taken(val picture: Picture, /** When it was photographed. */ val day: LocalDate?)

/** What the phone can do with pictures and PDFs. Everything throws if it does not work. */
interface Images {
    fun isPdf(uri: Uri): Boolean
    /** Turned upright, and at most [longest] pixels long. */
    fun take(uri: Uri, longest: Int): Taken
    /** As a JPEG file, which has no word about where it came from. */
    fun write(picture: Picture, quality: Int, out: OutputStream)
    /** At least about [longest] pixels long, if it has as many. */
    fun read(file: File, longest: Int): Picture?
    /** Throws a [at.linuxio.noteket.data.NotReadable] that says what is wrong with it. */
    fun checkPdf(file: File)
    fun pdfPages(file: File): Int
    fun pdfPage(file: File, page: Int, longest: Int): Picture?
}

/** Where the app's own files are, and how to get at others. */
interface Disk {
    val files: File
    val cache: File
    /** Bytes. */
    fun free(): Long
    /** Throws an [IOException] that says why it cannot be opened. */
    fun open(uri: Uri): InputStream
    /** What a file was called where it came from. */
    fun called(uri: Uri): String
}

/** A few texts under names, for what is chosen in the app. */
interface Notebook {
    fun read(name: String): String?
    fun write(name: String, text: String)
}

/** Other apps and the phone's settings. What gives a Boolean says whether there is somebody to do it. */
interface Phone {
    fun call(number: String): Boolean
    fun map(address: String): Boolean
    fun mail(address: String): Boolean
    /** In the browser, which is another app: this one stays without the internet. */
    fun web(address: String): Boolean
    /** Opens the calendar with everything filled in; the user saves it there, or not. */
    fun calendar(title: String, plan: Plan, place: String): Boolean
    fun share(files: List<File>, name: String?): Boolean
    /** True if the phone itself says that something was copied. */
    fun copy(name: String, text: String): Boolean
    fun notificationSettings(): Boolean
    fun lockSettings(): Boolean
}

/** What is another on each kind of phone. */
class Words(
    /** Where backups go if nobody has chosen anything. */
    val backups: String,
    val backupsStay: String,
    val elsewhere: String,
    val lost: String,
    val noNetwork: String,
    val cloud: String,
    val lock: String,
    val hide: String, val hideHint: String,
    val madeWith: String,
    /** What the app itself and everything in it may be used for. */
    val licences: List<Licence>,
)

expect val words: Words

class Licence(val title: String, val text: String)
