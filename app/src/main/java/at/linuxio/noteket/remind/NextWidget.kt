package at.linuxio.noteket.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import at.linuxio.noteket.App
import at.linuxio.noteket.MainActivity
import at.linuxio.noteket.R
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.logic.atTime
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.overdue
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.plusMinutes
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.toMillis
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** What is due next, on the home screen. */
class NextWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext as App
        val pending = goAsync()
        app.scope.launch {
            try {
                app.refreshWidget()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** The time stands there twice, once in the colour of what is late: only colours of the layout change with the home screen when it gets dark. */
        private class Row(val all: Int, val what: Int, val time: Int, val late: Int)

        private val rows = listOf(
            Row(R.id.row1, R.id.what1, R.id.when1, R.id.late1), Row(R.id.row2, R.id.what2, R.id.when2, R.id.late2),
            Row(R.id.row3, R.id.what3, R.id.when3, R.id.late3), Row(R.id.row4, R.id.what4, R.id.when4, R.id.late4),
        )

        fun refresh(context: Context, library: Library, now: LocalDateTime = LocalDateTime.now()) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, NextWidget::class.java))
            if (ids == null || ids.isEmpty()) return
            manager.updateAppWidget(ids, views(context, library, now, (context.applicationContext as App).lock.on))
            // it does not wake the phone: nobody looks at it while that sleeps
            val again = PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).setAction(Notices.WIDGET), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, stale(library, now).toMillis(), again)
        }

        /** When its words are not true any more: "Tomorrow" at midnight, and what has a time is late after that. */
        fun stale(library: Library, now: LocalDateTime): LocalDateTime {
            val today = now.toLocalDate()
            val times = library.plans.filter { it.open && it.due == today }.mapNotNull { plan -> plan.dueTime?.let { today.atTime(it).plusMinutes(1) } }
            return (times.filter { it > now } + today.plusDays(1).atTime(LocalTime(0, 0))).min()
        }

        /** While the app has a lock, the home screen says only how much there is. */
        fun views(context: Context, library: Library, now: LocalDateTime, hidden: Boolean = false): RemoteViews {
            val here = library.pets.filter { it.present }.map { it.id }.toSet()
            val open = library.plans.filter { it.open && it.petId in here }
            val plans = if (hidden) emptyList() else open.take(rows.size)
            val views = RemoteViews(context.packageName, R.layout.widget)
            for ((i, row) in rows.withIndex()) {
                val plan = plans.getOrNull(i)
                views.setViewVisibility(row.all, if (plan == null) View.GONE else View.VISIBLE)
                if (plan == null) continue
                views.setTextViewText(row.what, library.headline(plan))
                val late = plan.overdue(now)
                views.setViewVisibility(row.time, if (late) View.GONE else View.VISIBLE)
                views.setViewVisibility(row.late, if (late) View.VISIBLE else View.GONE)
                views.setTextViewText(if (late) row.late else row.time, plan.dueTime?.let { plan.due.atTime(it).near(now.toLocalDate()) } ?: plan.due.near(now.toLocalDate()))
            }
            views.setViewVisibility(R.id.nothing, if (plans.isEmpty()) View.VISIBLE else View.GONE)
            val due = open.count { it.due <= now.toLocalDate() }
            views.setTextViewText(R.id.nothing, if (!hidden || open.isEmpty()) context.getString(R.string.nothing) else if (due == 0) "Nothing due today" else "$due due today")
            val page = Intent(context, MainActivity::class.java).setAction(MainActivity.PLANNER).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0, page, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            return views
        }
    }
}
