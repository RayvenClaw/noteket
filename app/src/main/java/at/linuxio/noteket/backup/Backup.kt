package at.linuxio.noteket.backup

import android.content.ComponentName
import android.content.Context
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.net.Uri
import android.os.StatFs
import at.linuxio.noteket.App
import at.linuxio.noteket.data.BackupEvery
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.data.sha256
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The backup needs a passphrase to be read. */
class NeedsPassphrase : IOException("This backup is encrypted.")

/** Makes backups by itself, checks them, clears away old ones, and reads them again. */
class Backup(
    private val context: Context,
    private val repo: Repo,
    private val files: Files,
    private val store: Store,
    private val vault: Vault,
    private val phone: String,
    private val placeOf: (folder: String?) -> Place = { if (it == null) Downloads(context) else Tree(context, Uri.parse(it)) },
) {
    private val lock = Mutex()
    private val _progress = MutableStateFlow<Float?>(null)
    /** How far it is while something is written or read; null if nothing is. */
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    private val safety = File(context.filesDir, "before-restore")

    fun place() = placeOf(store.settings.value.backupFolder)

    /** Something has changed since the last backup, and that is long enough ago. */
    fun due(now: Long = System.currentTimeMillis()): Boolean {
        val every = store.settings.value.backupEvery
        val memory = store.memory.value
        if (every == BackupEvery.NEVER || memory.changed <= memory.backedUp) return false
        // the job does not come at the minute: a little early is better than a day late
        return now - memory.backupAt >= every.hours * 3600_000 - 2 * 3600_000 || now < memory.backupAt
    }

    /** What a job calls. Never throws: what goes wrong is kept for the user to see. */
    suspend fun runIfDue(): Boolean = runCatching {
        // asked only once it is its turn: another job may just have made the backup
        lock.withLock { if (due()) make() }
    }.isSuccess

    /** Makes a backup now, and returns its name. */
    suspend fun run(): String = lock.withLock { make() }

    /** Only while [lock] is held. */
    private suspend fun make(): String {
        try {
            val library = repo.load()
            if (library.empty) throw IOException("There is nothing to back up yet.")
            val state = store.memory.value.changed
            val key = store.memory.value.sealedKey.ifEmpty { null }?.let {
                vault.open(it) ?: throw IOException("The passphrase for backups is not known to this phone any more. Set it again.")
            }
            val now = LocalDateTime.now()
            val name = Names.make(phone, now, key != null)
            val size = withContext(Dispatchers.IO) {
                val place = place()
                write(place, name, library, key).also { clear(place, now) }
            }
            store.memory {
                it.copy(backedUp = state, backupAt = System.currentTimeMillis(), backupName = name, backupSize = size, backupError = "", backupErrorSince = 0)
            }
            return name
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!repo.load().empty) {
                val text = e.message?.takeIf { e is IOException } ?: "The backup did not work (${e.javaClass.simpleName})."
                store.memory { it.copy(backupError = text, backupErrorSince = if (it.backupErrorSince == 0L) System.currentTimeMillis() else it.backupErrorSince) }
            }
            throw e
        } finally {
            _progress.value = null
        }
    }

    /** Writes it, reads it again from where it lies now, and only then gives it its name. */
    private fun write(place: Place, name: String, library: Library, key: Key?): Long {
        _progress.value = 0f
        val contents = Archive.contents(library, store.settings.value, LocalDateTime.now().withNano(0).toString(), files::file, File::sha256)
        val need = contents.files.sumOf { it.size } + 5_000_000
        if (place is Downloads && StatFs(context.filesDir.path).availableBytes < need) {
            throw IOException("There is not enough free space for a backup: it needs about ${need / 1_000_000} MB.")
        }
        val draft = place.create(name)
        try {
            val out = Counting(draft.output())
            Archive.write(out, contents, key, files::file) { _progress.value = it * 0.7f }
            val read = draft.input().use { input ->
                Archive.read(input, { _, _ -> key ?: throw WrongPassphrase() }, { _progress.value = 0.7f + 0.3f * it })
            }
            if (read.library != library) throw BadBackup("The backup does not hold what it should.")
            draft.finish()
            return out.size
        } catch (e: Throwable) {
            draft.discard()
            throw e
        }
    }

    private fun clear(place: Place, now: LocalDateTime) {
        // the backup itself is fine even if an old one cannot be deleted
        runCatching {
            val all = place.list()
            val old = Names.outdated(all.map { it.name }, phone, store.settings.value.backupKeep, now).toSet()
            all.filter { it.name in old }.forEach { runCatching { place.delete(it) } }
        }
    }

    suspend fun list(): List<Found> = withContext(Dispatchers.IO) { place().list().sortedByDescending { Names.at(it.name) } }

    // ---- the passphrase ----

    suspend fun setPassphrase(passphrase: String?) = withContext(Dispatchers.Default) {
        // making the key takes some seconds, on purpose
        _progress.value = 0f
        val sealed = try {
            if (passphrase == null) "" else vault.seal(Key.make(passphrase))
        } finally {
            _progress.value = null
        }
        // the next backup is another one than the last
        store.memory { it.copy(sealedKey = sealed, changed = maxOf(System.currentTimeMillis(), it.changed + 1), backupAt = 0) }
    }

    // ---- restoring ----

    private fun open(uri: Uri): InputStream = try {
        if (uri.scheme == "file") File(uri.path!!).inputStream() else context.contentResolver.openInputStream(uri)
    } catch (e: SecurityException) {
        throw IOException("The app may not read this file.", e)
    } ?: throw IOException("This file cannot be opened.")

    /** The key for a file: the one of this phone if it fits, or else from the passphrase. */
    private fun keyFor(passphrase: String?): (ByteArray, Int) -> Key = { salt, rounds ->
        val own = store.memory.value.sealedKey.ifEmpty { null }?.let(vault::open)
        when {
            passphrase != null -> Key.make(passphrase, salt, rounds)
            own != null && own.rounds == rounds && own.salt.contentEquals(salt) -> own
            else -> throw NeedsPassphrase()
        }
    }

    /** Reads all of a backup without changing anything. */
    suspend fun check(uri: Uri, passphrase: String? = null): Contents = withContext(Dispatchers.IO) {
        lock.withLock {
            _progress.value = 0f
            try {
                open(uri).use { input -> Archive.read(input, keyFor(passphrase), { _progress.value = it }, ::sound) }
            } finally {
                _progress.value = null
            }
        }
    }

    /**
     * Puts a backup in the place of everything. First the pictures are written beside the old ones, then the database is
     * changed in one step; whatever happens in between, there is either the old state or the new one. What was there before
     * is kept, see [undoRestore].
     */
    suspend fun restore(uri: Uri, passphrase: String? = null): Contents = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                _progress.value = 0f
                val before = repo.load()
                val fromSafety = uri.path?.startsWith(safety.path) == true
                if (!before.empty && !fromSafety) {
                    safety.deleteRecursively()
                    write(Plain(safety), Names.make(phone, LocalDateTime.now(), false), before, null)
                }
                val contents = open(uri).use { input ->
                    Archive.read(input, keyFor(passphrase), { _progress.value = it }, { sound(it); roomFor(it) }) { packed, from -> files.restore(packed.name, packed.sha256, from) }
                }
                repo.replace(contents.library)
                val folder = store.settings.value.backupFolder
                store.settings { contents.settings.copy(backupFolder = folder) }
                if (fromSafety) safety.deleteRecursively()
                contents
            } finally {
                _progress.value = null
            }
        }
    }

    private fun sound(contents: Contents) {
        Archive.flaw(contents.library)?.let { throw BadBackup("This backup cannot be used: $it.") }
    }

    private fun roomFor(contents: Contents) {
        val need = contents.files.sumOf { it.size } + 20_000_000
        if (StatFs(context.filesDir.path).availableBytes < need) throw IOException("There is not enough free space: this backup needs about ${need / 1_000_000} MB.")
    }

    /** The state before the last restoring, if there was one. */
    fun beforeRestore(): Found? = Plain(safety).list().maxByOrNull { it.name }

    companion object {
        private const val PERIODIC = 1
        private const val SOON = 2

        /** Looks every few hours whether a backup is due; the phone chooses a good moment. */
        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(PERIODIC) != null) return
            jobs.schedule(
                JobInfo.Builder(PERIODIC, ComponentName(context, BackupJob::class.java))
                    .setPeriodic(6 * 3600_000L)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build(),
            )
        }

        /** When the user leaves the app: some phones never run what is periodic. */
        fun soon(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(SOON, ComponentName(context, BackupJob::class.java)).setMinimumLatency(1000).setOverrideDeadline(60_000).build(),
            )
        }
    }
}

class BackupJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as App
        work = app.scope.launch {
            val ok = app.backup.runIfDue()
            if (!ok) app.notices.backupTrouble()
            // the periodic one comes again by itself
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
