package at.linuxio.noteket

import android.app.KeyguardManager
import android.content.Context
import at.linuxio.noteket.backup.Backup
import at.linuxio.noteket.backup.Downloads
import at.linuxio.noteket.backup.Place
import at.linuxio.noteket.backup.Tree
import at.linuxio.noteket.backup.Vault
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.data.Trash
import at.linuxio.noteket.phone.AndroidDisk
import at.linuxio.noteket.phone.AndroidImages
import at.linuxio.noteket.phone.Preferences
import at.linuxio.noteket.phone.awake

// The parts of the app as they are on Android.

fun Store(context: Context) = Store(Preferences(context))
fun Trash(context: Context) = Trash(context.filesDir)
fun Files(context: Context) = Files(AndroidDisk(context), AndroidImages(context))

fun Lock(context: Context, store: Store, clock: () -> Long = ::awake): Lock {
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    return Lock(store, clock) { keyguard.isDeviceSecure }
}

fun Backup(
    context: Context, repo: Repo, files: Files, store: Store, vault: Vault, phone: String,
    placeOf: (folder: String?) -> Place = { if (it == null) Downloads(context) else Tree(context, android.net.Uri.parse(it)) },
) = Backup(AndroidDisk(context), repo, files, store, vault, phone, placeOf)
