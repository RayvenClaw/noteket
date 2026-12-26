package at.linuxio.noteket.phone

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import android.provider.CalendarContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.logic.toMillis
import java.io.FileNotFoundException
import kotlinx.datetime.LocalDateTime

class AndroidDisk(private val context: Context) : Disk {
    override val files: File get() = context.filesDir
    override val cache: File get() = context.cacheDir
    override fun free() = StatFs(context.filesDir.path).availableBytes

    override fun open(uri: Uri): InputStream = try {
        if (uri.scheme == "file") File(uri.path!!).inputStream() else context.contentResolver.openInputStream(uri)
    } catch (e: SecurityException) {
        throw IOException("The app may not read this file.", e)
    } catch (e: FileNotFoundException) {
        throw IOException("This file cannot be opened. Is it still there?", e)
    } ?: throw IOException("This file cannot be opened.")

    override fun called(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
}

class Preferences(context: Context) : Notebook {
    private val file = context.getSharedPreferences("noteket", Context.MODE_PRIVATE)
    override fun read(name: String): String? = file.getString(name, null)
    override fun write(name: String, text: String) = file.edit { putString(name, text) }
}

class AndroidPhone(private val context: Context) : Phone {
    private fun open(intent: Intent) = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun code(text: String) = android.net.Uri.encode(text)

    override fun call(number: String) = open(Intent(Intent.ACTION_DIAL, "tel:${code(number)}".toUri()))
    override fun map(address: String) = open(Intent(Intent.ACTION_VIEW, "geo:0,0?q=${code(address)}".toUri()))
    override fun mail(address: String) = open(Intent(Intent.ACTION_SENDTO, "mailto:${code(address)}".toUri()))
    override fun web(address: String) = open(Intent(Intent.ACTION_VIEW, address.toUri()))

    override fun calendar(title: String, plan: Plan, place: String): Boolean {
        val time = plan.dueTime
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title).putExtra(CalendarContract.Events.EVENT_LOCATION, place).putExtra(CalendarContract.Events.DESCRIPTION, plan.note)
        if (time != null) {
            val at = LocalDateTime(plan.due, time).toMillis()
            intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 30 * 60_000)
        } else {
            // whole days are counted in Greenwich
            intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, plan.due.toEpochDays().toLong() * 86_400_000L)
        }
        return open(intent)
    }

    override fun share(files: List<File>, name: String?): Boolean {
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
        val type = if (files.all { it.name.endsWith(".pdf") }) "application/pdf" else if (files.all { it.name.endsWith(".jpg") }) "image/jpeg" else "*/*"
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single()) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        intent.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newUri(context.contentResolver, name ?: files.first().name, uris.first())
        return open(Intent.createChooser(intent, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun copy(name: String, text: String): Boolean {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, text))
        return Build.VERSION.SDK_INT >= 33
    }

    override fun notificationSettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    override fun lockSettings() = open(Intent(Settings.ACTION_SECURITY_SETTINGS))
}
