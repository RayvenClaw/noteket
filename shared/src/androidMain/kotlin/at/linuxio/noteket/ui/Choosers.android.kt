package at.linuxio.noteket.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import at.linuxio.noteket.Core
import at.linuxio.noteket.Lock
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.data.NotReadable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Leaves for another app and comes back with something, which is no reason to shut this one. */
private fun <I> Shell.fetch(with: ActivityResultLauncher<I>, input: I) {
    app.lock.errand()
    with.launch(input)
}

@Composable
actual fun rememberTaking(many: Boolean, onTaken: (List<Attachment>) -> Unit): Taking {
    val shell = shell
    val context = LocalContext.current
    var busy by remember { mutableIntStateOf(0) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }

    /** [otherwise] is another way to the same file, if the phone cannot hand it over like this. */
    fun take(uris: List<Uri>, otherwise: (() -> Unit)? = null, after: () -> Unit = {}) {
        if (uris.isEmpty()) return
        busy++
        shell.run {
            val taken = mutableListOf<Attachment>()
            try {
                shell.app.files.each(uris, taken) { shell.app.files.take(it) }
            } catch (e: NotReadable) {
                if (otherwise == null || e.cause !is FileNotFoundException) throw e
                shell.toast = Toast("The phone's picture chooser did not hand over the picture.", "Other way", otherwise)
            } finally {
                busy--
                after()
                if (taken.isNotEmpty()) onTaken(taken)
            }
        }
    }

    val classic = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { take(if (many) it else it.take(1)) }
    val otherWay = { shell.fetch(classic, arrayOf("image/*")) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(listOfNotNull(it), otherWay) }
    val several = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { take(it, otherWay) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { take(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = shot?.let(::File)
        shot = null
        if (ok && file != null) take(listOf(Uri.fromFile(file)), after = { file.delete() }) else file?.delete()
    }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    return Taking(
        camera = {
            val file = File(context.cacheDir, "camera/${UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
            shot = file.path
            // a phone without a camera app
            runCatching { shell.fetch(camera, FileProvider.getUriForFile(context, "${context.packageName}.files", file)) }.onFailure { shell.say("There is no camera app on this phone.") }
        },
        pictures = { runCatching { shell.fetch(if (many) several else one, images) }.onFailure { shell.say("There is no app to choose pictures with.") } },
        document = { runCatching { shell.fetch(pdf, arrayOf("application/pdf")) }.onFailure { shell.say("There is no app to choose files with.") } },
        busy = busy > 0,
    )
}

/** Begins where the backups are, if nobody has chosen another folder. */
private class BackupFile : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>) = super.createIntent(context, input).putExtra(
        DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/noteket"),
    )
}

@Composable
actual fun rememberBackupChooser(onChosen: (Uri) -> Unit): () -> Unit {
    val shell = shell
    val choose = rememberLauncherForActivityResult(BackupFile()) { uri -> if (uri != null) onChosen(uri) }
    return { shell.fetch(choose, arrayOf("application/zip", "application/octet-stream", "*/*")) }
}

/** Only folders of this phone: no cloud can be chosen by mistake. */
private class LocalTree : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?) = super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

@Composable
actual fun rememberFolderChooser(onChosen: (String) -> Unit): () -> Unit {
    val shell = shell
    val resolver = LocalContext.current.contentResolver
    val folder = rememberLauncherForActivityResult(LocalTree()) { uri ->
        if (uri != null) {
            val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { resolver.takePersistableUriPermission(uri, both) }.onSuccess {
                shell.app.store.settings.value.backupFolder?.let { old -> if (old != uri.toString()) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), both) } }
                onChosen(uri.toString())
            }.onFailure { shell.say("This folder cannot be used. Choose another one.") }
        }
    }
    return { shell.fetch(folder, null) }
}

@Composable
actual fun rememberSaver(mime: String, write: suspend (OutputStream) -> Unit): (String) -> Unit {
    val shell = shell
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) shell.run {
            val out = withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt") } ?: throw IOException("This file cannot be written.")
            try {
                write(out)
            } finally {
                withContext(Dispatchers.IO) { out.close() }
            }
            shell.say("Saved")
        }
    }
    return { name -> shell.fetch(save, name) }
}

@Composable
actual fun rememberNotificationAsk(onAnswer: (Boolean) -> Unit): () -> Unit {
    val shell = shell
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswer(it) }
    return { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else shell.openNotificationSettings() }
}

@Composable
actual fun rememberOpener(): (title: String, done: () -> Unit) -> Unit {
    val activity = LocalActivity.current
    val lock = (LocalContext.current.applicationContext as Core).lock
    return { title, done -> activity?.let { lock.ask(it, title, done) } }
}

/** The phone's own question. [done] is told about success only: there is a button to try again. */
private fun Lock.ask(activity: Activity, title: String, done: () -> Unit) {
    errand()
    val prompt = BiometricPrompt.Builder(activity).setTitle(title)
    if (Build.VERSION.SDK_INT >= 30) prompt.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
    else @Suppress("DEPRECATION") prompt.setDeviceCredentialAllowed(true)
    prompt.build().authenticate(
        CancellationSignal(), activity.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done()
            override fun onAuthenticationError(code: Int, text: CharSequence) = stayed()
        },
    )
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

actual val wholeScreen = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

@Composable
actual fun DialogBars(dark: Boolean) {
    val view = LocalView.current
    // before its first picture: how it comes and what it dims is drawn in it, and the phone shall add nothing of its own
    DisposableEffect(view) {
        (view.parent as? DialogWindowProvider)?.window?.run {
            setWindowAnimations(0)
            setDimAmount(0f)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        onDispose { }
    }
    LaunchedEffect(view, dark) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
actual val typing: Boolean @Composable get() = WindowInsets.isImeVisible
