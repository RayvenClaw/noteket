package at.linuxio.noteket.remind

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import at.linuxio.noteket.App
import at.linuxio.noteket.MainActivity
import at.linuxio.noteket.R
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.logic.Moment
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.moments
import at.linuxio.noteket.logic.text
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.launch

/** These are done by saying what happened, so a tap on "Done" opens the form. */
fun needsForm(kind: Kind) = kind == Kind.VET || kind == Kind.VACCINE || kind == Kind.WEIGHT || kind == Kind.MEASURE

/** Sets one alarm for the next thing to tell, and tells it. */
class Notices(private val context: Context, private val store: Store) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannel(
            NotificationChannel(DUE, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "Appointments, medicine, care and food" },
        )
        manager.createNotificationChannel(
            NotificationChannel(BACKUP, "Backup problems", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Only if backups have not worked for days" },
        )
    }

    fun allowed() = manager.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun local(seconds: Long) = LocalDateTime.ofEpochSecond(seconds, 0, ZoneOffset.UTC)

    /** Up to when everything has been told; after a journey west that would lie in the future. */
    private fun toldUntil(now: LocalDateTime): LocalDateTime {
        val told = store.memory.value.toldUntil
        return if (told == 0L) now else minOf(local(told), now)
    }

    private fun Library.coming(after: LocalDateTime): List<Moment> = store.settings.value.let { moments(it.remindAt, it.birthdays, after) }

    /** It is time to speak of it. One that was ticked off meanwhile and comes again tomorrow is not. */
    fun isUp(plan: Plan, now: LocalDateTime = LocalDateTime.now()) =
        plan.open && plan.due.atTime(plan.dueTime ?: store.settings.value.remindAt).minusMinutes((plan.before.maxOrNull() ?: 0).toLong()) <= now

    /** After every change, after a restart, and when the clock is set. */
    fun schedule(library: Library, now: LocalDateTime = LocalDateTime.now()) {
        if (store.memory.value.toldUntil == 0L) told(now)
        // what is not due any more need not be on the screen
        val open = library.plans.filter { isUp(it, now) }
        for (shown in runCatching { manager.activeNotifications }.getOrDefault(emptyList())) {
            val tag = shown.tag ?: continue
            if (tag.startsWith("plan-") && open.none { "plan-${it.id}" == tag }) manager.cancel(tag, 0)
        }
        val next = library.coming(toldUntil(now)).firstOrNull()
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).setAction(TELL), FLAGS)
        if (next == null) return alarms.cancel(intent)
        setAlarm(next.at, intent)
    }

    private fun setAlarm(at: LocalDateTime, intent: PendingIntent) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        }
    }

    private fun told(until: LocalDateTime) = store.memory { it.copy(toldUntil = until.toEpochSecond(ZoneOffset.UTC)) }

    /** Tells what has become due since the last time, each thing once, and waits for the next. */
    fun tell(library: Library, now: LocalDateTime = LocalDateTime.now()) {
        val due = library.coming(toldUntil(now)).filter { it.at <= now }
        for (moment in due.associateBy { it.tag }.values) show(library, moment)
        told(now)
        schedule(library, now)
    }

    private fun page(action: String, id: Long) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).setAction(action).setData("noteket:$id".toUri()).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        FLAGS,
    )

    private fun order(action: String, id: Long) =
        PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).setAction(action).setData("noteket:$id".toUri()), FLAGS)

    fun show(library: Library, moment: Moment) {
        if (!allowed()) return
        val plan = library.plan(moment.planId)
        val reminder = plan != null && moment.tag.startsWith("plan-")
        val open = when {
            reminder -> page(MainActivity.PLAN, plan.id)
            moment.petId != null -> page(MainActivity.PET, moment.petId)
            else -> page(MainActivity.FOOD, moment.tag.substringAfter('-').toLongOrNull() ?: 0)
        }
        val notice = NotificationCompat.Builder(context, DUE)
            .setSmallIcon(R.drawable.notification)
            .setColor(0xff0b6e6a.toInt())
            .setContentTitle(moment.title)
            .setContentText(moment.text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            // what a locked phone shows if its owner wants nothing private there
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, DUE).setSmallIcon(R.drawable.notification).setColor(0xff0b6e6a.toInt()).setContentTitle("Something is due").build())
        if (reminder) {
            notice.addAction(0, "Done", if (needsForm(plan.kind)) page(MainActivity.TICK, plan.id) else order(DONE, plan.id))
            notice.addAction(0, "In an hour", order(LATER, plan.id))
        }
        notify(moment.tag, notice)
    }

    private fun notify(tag: String, notice: NotificationCompat.Builder) {
        // the permission can be taken away at any time
        try {
            manager.notify(tag, 0, notice.build())
        } catch (_: SecurityException) {
        }
    }

    fun done(planId: Long) = manager.cancel("plan-$planId", 0)

    fun later(planId: Long) {
        done(planId)
        setAlarm(LocalDateTime.now().plusHours(1), order(AGAIN, planId))
    }

    fun again(library: Library, plan: Plan) =
        show(library, Moment(LocalDateTime.now(), "plan-${plan.id}", library.headline(plan), library.text(plan, LocalDateTime.now()), plan.petId, plan.id))

    /** Only after some days: a card may just have been taken out. */
    fun backupTrouble() {
        val memory = store.memory.value
        if (memory.backupError.isEmpty() || System.currentTimeMillis() - memory.backupErrorSince < 2 * 24 * 3600_000L || !allowed()) return
        val notice = NotificationCompat.Builder(context, BACKUP)
            .setSmallIcon(R.drawable.notification)
            .setColor(0xff0b6e6a.toInt())
            .setContentTitle("Backups do not work")
            .setContentText(memory.backupError)
            .setStyle(NotificationCompat.BigTextStyle().bigText(memory.backupError))
            .setContentIntent(page(MainActivity.BACKUP, 0))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        notify("backup", notice)
    }

    companion object {
        const val DUE = "due"
        const val BACKUP = "backup"
        const val TELL = "at.linuxio.noteket.TELL"
        const val DONE = "at.linuxio.noteket.DONE"
        const val LATER = "at.linuxio.noteket.LATER"
        const val AGAIN = "at.linuxio.noteket.AGAIN"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}

/** The alarm, the buttons of a notification, and everything after which alarms have to be set anew. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        val id = intent.data?.schemeSpecificPart?.toLongOrNull()
        val pending = goAsync()
        app.scope.launch {
            try {
                val library = app.repo.load()
                when (intent.action) {
                    Notices.DONE -> {
                        id?.let { app.repo.tick(it) }
                        id?.let(app.notices::done)
                    }
                    Notices.LATER -> id?.let(app.notices::later)
                    Notices.AGAIN -> library.plan(id)?.takeIf { app.notices.isUp(it) }?.let {
                        app.notices.again(library, it)
                    }
                    else -> app.notices.tell(library)
                }
                app.refreshWidget()
            } finally {
                pending.finish()
            }
        }
    }
}
