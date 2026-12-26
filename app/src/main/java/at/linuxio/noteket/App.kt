package at.linuxio.noteket

import android.app.Application
import at.linuxio.noteket.backup.Jobs
import at.linuxio.noteket.backup.PhoneVault
import at.linuxio.noteket.data.Db
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.open
import at.linuxio.noteket.phone.AndroidDisk
import at.linuxio.noteket.phone.AndroidPhone
import at.linuxio.noteket.remind.NextWidget
import at.linuxio.noteket.remind.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Puts the parts together. There is one of each. */
open class App : Application(), Core {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override val version get() = BuildConfig.VERSION_NAME
    override val disk by lazy { AndroidDisk(this) }
    override val phone by lazy { AndroidPhone(this) }
    override val store by lazy { Store(this) }
    override val files by lazy { Files(this) }
    override val repo by lazy { Repo(Db.open(this), files, store, Trash(this)) }
    override val lock by lazy { Lock(this, store) }
    val notices by lazy { Notices(this, store) }
    override val reminders get() = notices
    override val backup by lazy { Backup(this, repo, files, store, PhoneVault(), store.phone) }

    override fun onCreate() {
        super.onCreate()
        repo.onChange = { library ->
            notices.schedule(library)
            NextWidget.refresh(this, library)
        }
        scope.launch {
            notices.tell(repo.load())
            repo.clean()
            Jobs.schedule(this@App)
        }
    }

    /** After another choice in the settings. */
    override suspend fun remind() = withContext(Dispatchers.Default) { notices.schedule(repo.load()) }

    override suspend fun refreshOutside() = refreshWidget()
    suspend fun refreshWidget() = NextWidget.refresh(this, repo.load())
}
