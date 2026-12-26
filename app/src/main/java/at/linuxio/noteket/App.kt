package at.linuxio.noteket

import android.app.Application
import at.linuxio.noteket.backup.Backup
import at.linuxio.noteket.backup.PhoneVault
import at.linuxio.noteket.data.Db
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.data.Trash
import at.linuxio.noteket.remind.NextWidget
import at.linuxio.noteket.remind.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Puts the parts together. There is one of each. */
open class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store by lazy { Store(this) }
    val files by lazy { Files(this) }
    val repo by lazy { Repo(Db.open(this), files, store, Trash(this)) }
    val lock by lazy { Lock(this, store) }
    val notices by lazy { Notices(this, store) }
    val backup by lazy { Backup(this, repo, files, store, PhoneVault(), store.phone) }

    override fun onCreate() {
        super.onCreate()
        repo.onChange = { library ->
            notices.schedule(library)
            NextWidget.refresh(this, library)
        }
        scope.launch {
            notices.tell(repo.load())
            repo.clean()
            Backup.schedule(this@App)
        }
    }

    /** After another choice in the settings. */
    suspend fun remind() = withContext(Dispatchers.Default) { notices.schedule(repo.load()) }

    suspend fun refreshWidget() = NextWidget.refresh(this, repo.load())
}
