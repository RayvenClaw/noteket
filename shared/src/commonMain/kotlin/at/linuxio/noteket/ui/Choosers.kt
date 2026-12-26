package at.linuxio.noteket.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties
import at.linuxio.noteket.data.Attachment
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Uri

// What the phone itself shows to choose something, and what it does with "back".

/** The ways to a picture: the camera, the phone's pictures, or a PDF. */
class Taking(val camera: () -> Unit, val pictures: () -> Unit, val document: () -> Unit, val busy: Boolean)

@Composable
expect fun rememberTaking(many: Boolean = true, onTaken: (List<Attachment>) -> Unit): Taking

/** Chooses a backup, wherever it is. */
@Composable
expect fun rememberBackupChooser(onChosen: (Uri) -> Unit): () -> Unit

/** Chooses a folder for backups. It is told in the form in which the settings keep it. */
@Composable
expect fun rememberFolderChooser(onChosen: (String) -> Unit): () -> Unit

/** Saves a file wherever the user wants it: called with its name, it asks for the place. */
@Composable
expect fun rememberSaver(mime: String, write: suspend (OutputStream) -> Unit): (String) -> Unit

/** Asks whether the app may remind. */
@Composable
expect fun rememberNotificationAsk(onAnswer: (Boolean) -> Unit): () -> Unit

/** The phone's own question for finger, face or PIN. It tells about success only: there is a button to try again. */
@Composable
expect fun rememberOpener(): (title: String, done: () -> Unit) -> Unit

@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** The page goes along with the finger: [onMove] is told how far it is, from 0 to 1, and [onStay] that the finger went back. */
@Composable
expect fun BackGesture(enabled: Boolean, onMove: suspend (Float) -> Unit, onBack: () -> Unit, onStay: () -> Unit)

/** For a dialog as large as the screen. */
expect val wholeScreen: DialogProperties

/** Such a dialog has a window of its own, which knows only whether the phone is dark. */
@Composable
expect fun DialogBars(dark: Boolean)

/** Whether the keyboard is there, or on its way. */
@get:Composable
expect val typing: Boolean
