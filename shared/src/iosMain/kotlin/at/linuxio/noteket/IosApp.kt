@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.ComposeUIViewController
import at.linuxio.noteket.backup.Backup
import at.linuxio.noteket.backup.Chosen
import at.linuxio.noteket.backup.Keychain
import at.linuxio.noteket.backup.Plain
import at.linuxio.noteket.data.Db
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.Repo
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.data.Theme
import at.linuxio.noteket.data.Trash
import at.linuxio.noteket.data.open
import at.linuxio.noteket.phone.Gcm
import at.linuxio.noteket.phone.IosDisk
import at.linuxio.noteket.phone.IosImages
import at.linuxio.noteket.phone.IosPhone
import at.linuxio.noteket.phone.Link
import at.linuxio.noteket.phone.Notes
import at.linuxio.noteket.phone.gcm
import at.linuxio.noteket.phone.onMain
import at.linuxio.noteket.phone.warn
import at.linuxio.noteket.phone.words
import at.linuxio.noteket.remind.IosNotices
import at.linuxio.noteket.ui.Frame
import at.linuxio.noteket.ui.Look
import at.linuxio.noteket.ui.Nav
import at.linuxio.noteket.ui.Order
import at.linuxio.noteket.ui.Page
import at.linuxio.noteket.ui.Shell
import at.linuxio.noteket.ui.obey
import at.linuxio.noteket.ui.page
import at.linuxio.noteket.ui.receive
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UIKit.UIColor
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSObject
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

/** Puts the parts together on an iPhone. ios/Noteket makes one of it when the app starts, and tells it what the phone tells an app. */
class IosApp(crypto: Gcm) : Core {
    init { gcm = crypto }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "?"
    override val disk = IosDisk()
    override val phone = IosPhone()
    override val store = Store(Notes(disk.files))
    override val files = Files(disk, IosImages())
    override val repo = Repo(Db.open(disk.files), files, store, Trash(disk.files))
    override val lock = Lock(store) { LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null) }
    private val notices = IosNotices(store)
    override val reminders get() = notices
    override val backup = Backup(disk, repo, files, store, Keychain(), store.phone) { folder ->
        if (folder == null) Plain(disk.shown, words.backups, near = true)
        else Chosen(folder) { new -> store.settings { if (it.backupFolder == folder) it.copy(backupFolder = new) else it } }
    }

    /** What the app was opened for, until it has been done. */
    private val orders = Channel<suspend (Shell) -> Unit>(Channel.UNLIMITED)

    override suspend fun remind() = withContext(Dispatchers.Default) { notices.schedule(repo.load()) }
    override suspend fun refreshOutside() = Unit

    /** Before the app has finished launching: later the phone does not take any of this. */
    fun start() {
        UNUserNotificationCenter.currentNotificationCenter().delegate = answers
        BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(WORK, null) { task -> if (task != null) work(task) }
        repo.onChange = { notices.schedule(it) }
        scope.launch {
            repo.load()
            repo.clean()
        }
        val center = NSNotificationCenter.defaultCenter
        fun on(name: String?, work: () -> Unit) = center.addObserverForName(name, null, NSOperationQueue.mainQueue) { work() }
        on(UIApplicationWillResignActiveNotification) { if (lock.on || store.memory.value.secure) cover(true) }
        on(UIApplicationDidEnterBackgroundNotification) {
            lock.leave()
            goodbye()
        }
        on(UIApplicationWillEnterForegroundNotification) {
            lock.come()
            // time has passed, and only the next few reminders were handed over
            scope.launch { remind() }
        }
        // the page that asks for the finger needs a moment to be drawn; before that the old one would be seen
        on(UIApplicationDidBecomeActiveNotification) { dispatch_after(dispatch_time(DISPATCH_TIME_NOW, if (lock.shut.value) 200_000_000 else 0), dispatch_get_main_queue()) { cover(false) } }
    }

    fun order(name: String, id: Long) {
        val order = Order.entries.firstOrNull { it.name == name } ?: return
        orders.trySend { it.obey(order, id) }
    }

    /** Pictures and PDFs that another app hands over. */
    fun receive(urls: List<NSURL>) { orders.trySend { it.receive(urls.map(::Link)) } }

    // ---- the page ----

    private var window: UIWindow? = null
    private var ground: UIView? = null

    fun page(window: UIWindow): UIViewController {
        this.window = window
        return ComposeUIViewController {
            val settings by store.settings.collectAsState()
            val dark = settings.theme.dark(isSystemInDarkTheme())
            LaunchedEffect(settings.theme, dark) { dress(settings.theme, dark) }
            val nav = rememberSaveable(saver = Nav.saver) { Nav().apply { store.settings.value.start.page.let { if (it != Page.Home) choose(it) } } }
            val scope = rememberCoroutineScope()
            val shell = remember { Shell(this, nav, scope) }
            LaunchedEffect(shell) { for (order in orders) order(shell) }
            Frame(shell)
        }
    }

    /** What the phone draws itself, such as the clock and its own pages, is as dark as the app. */
    private fun dress(theme: Theme, dark: Boolean) {
        window?.overrideUserInterfaceStyle = when (theme) {
            Theme.SYSTEM -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            Theme.LIGHT -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            Theme.DARK -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        window?.backgroundColor = colour(dark)
    }

    private fun colour(dark: Boolean) = Look(dark, 0).bg.let { UIColor(red = it.red.toDouble(), green = it.green.toDouble(), blue = it.blue.toDouble(), alpha = 1.0) }

    /** Lies over everything while the phone takes the picture for the app switcher. */
    private fun cover(on: Boolean) {
        ground?.removeFromSuperview()
        ground = null
        val window = window ?: return
        if (on) ground = UIView(window.bounds).apply {
            backgroundColor = window.backgroundColor ?: colour(false)
            autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            window.addSubview(this)
        }
    }

    // ---- behind the page ----

    /** The phone lets an app go on for some seconds after it was left. */
    private fun goodbye() {
        ask()
        if (!backup.due()) return
        val app = UIApplication.sharedApplication
        var time = UIBackgroundTaskInvalid
        fun over() = onMain {
            if (time != UIBackgroundTaskInvalid) app.endBackgroundTask(time)
            time = UIBackgroundTaskInvalid
        }
        time = app.beginBackgroundTaskWithName("backup") { over() }
        scope.launch {
            if (!backup.runIfDue()) notices.backupTrouble()
            over()
        }
    }

    /** Asks for a while in the background, some time later: at night, mostly, while the phone is charged. */
    private fun ask() {
        val wish = BGProcessingTaskRequest(WORK).apply { earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(6 * 3600.0) }
        if (!BGTaskScheduler.sharedScheduler.submitTaskRequest(wish, null)) warn("the phone gives no time in the background")
    }

    private fun work(task: BGTask) {
        ask()
        val job = scope.launch {
            // only the next few reminders were handed over
            remind()
            val ok = backup.runIfDue()
            if (!ok) notices.backupTrouble()
            task.setTaskCompletedWithSuccess(ok)
        }
        task.expirationHandler = {
            job.cancel()
            task.setTaskCompletedWithSuccess(false)
        }
    }

    /** Taps on a notification and on its buttons. */
    private val answers = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: UNNotification, withCompletionHandler: (UNNotificationPresentationOptions) -> Unit) =
            withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound)

        override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
            val content = didReceiveNotificationResponse.notification.request.content
            val order = content.userInfo["order"] as? String ?: return withCompletionHandler()
            val id = (content.userInfo["id"] as? String)?.toLongOrNull() ?: 0
            val action = didReceiveNotificationResponse.actionIdentifier
            scope.launch {
                try {
                    val library = repo.load()
                    val plan = library.plan(id)
                    when (action) {
                        IosNotices.LATER -> notices.later(library, id)
                        IosNotices.DONE -> if (plan != null && at.linuxio.noteket.logic.needsForm(plan.kind)) order(Order.TICK.name, id) else {
                            val turn = (content.userInfo["turn"] as? String)?.ifEmpty { null }
                            if (repo.tick(id, turn = turn) != null) notices.done(id) else notices.again(repo.now(), id)
                        }
                        else -> order(order, id)
                    }
                } catch (e: Exception) {
                    warn("cannot do what the notification asks for", e)
                } finally {
                    onMain(withCompletionHandler)
                }
            }
        }
    }

    private companion object {
        const val WORK = "at.linuxio.noteket.work"
    }
}
