package at.linuxio.noteket

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.noteket.data.Kind
import at.linuxio.noteket.data.Memory
import at.linuxio.noteket.data.Pet
import at.linuxio.noteket.data.Plan
import at.linuxio.noteket.data.Settings
import at.linuxio.noteket.remind.AlarmReceiver
import at.linuxio.noteket.remind.Notices
import at.linuxio.noteket.logic.of
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.plusDays
import at.linuxio.noteket.logic.minusDays
import at.linuxio.noteket.logic.plusHours
import at.linuxio.noteket.logic.minusHours
import at.linuxio.noteket.logic.minusMinutes
import at.linuxio.noteket.logic.plusMinutes
import at.linuxio.noteket.logic.atTime
import at.linuxio.noteket.logic.toLocalDate
import at.linuxio.noteket.logic.toLocalTime
import at.linuxio.noteket.logic.ofMillis
import at.linuxio.noteket.logic.near
import at.linuxio.noteket.logic.toWall
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The alarm and what the phone shows, against the clock of the machine. */
@RunWith(AndroidJUnit4::class)
class NoticesTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getString("android.title") }
    // to the minute, and never so that today ends in between
    private val now = LocalDate.now().atTime(12, 0)

    @Before fun start() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.store.settings { Settings(birthdays = false) }
        runBlocking { app.repo.load() }
        app.store.memory { Memory() }
    }

    private fun nextAlarm(): LocalDateTime? =
        alarms.scheduledAlarms.minByOrNull { it.triggerAtMs }?.let { LocalDateTime.ofMillis(it.triggerAtMs) }

    private fun tablet(at: LocalDateTime) = runBlocking {
        val pet = app.repo.save(Pet(name = "Mimi"))
        app.repo.save(Plan(kind = Kind.MEDICINE, title = "Tablet", due = at.toLocalDate(), anchor = at.toLocalDate(), dueTime = at.toLocalTime(), every = 1), listOf(pet))
    }

    private fun waitFor(check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!check() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue(check())
    }

    @Test fun `a new plan sets the alarm, and it is told once`() = runBlocking {
        val due = now.plusDays(2)
        tablet(due)
        assertEquals(due, nextAlarm())
        val library = app.repo.now()
        app.notices.tell(library, due.minusMinutes(1))
        assertEquals(emptyList<String>(), shown)
        app.notices.tell(library, due)
        assertEquals(listOf("Mimi: Tablet"), shown)
        // the next one is the tablet of the day after, whether or not anybody ticks this one off
        assertEquals(due.plusDays(1), nextAlarm())
        app.notices.done(1)
        app.notices.tell(library, due.plusMinutes(5))
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun `after a restart the alarm is set again`() {
        val due = now.plusDays(2)
        tablet(due)
        // Android forgets all alarms when it is switched off
        alarms.scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        assertEquals(null, nextAlarm())
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(Intent.ACTION_BOOT_COMPLETED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        waitFor { nextAlarm() == due }
    }

    @Test fun `what was due while the phone was off is told afterwards`() = runBlocking {
        val due = now.plusDays(2)
        tablet(due)
        app.notices.tell(app.repo.now(), due.plusHours(3))
        assertEquals(listOf("Mimi: Tablet"), shown)
    }

    @Test fun `what is told a day late does not say today`() = runBlocking {
        val due = now.plusDays(2)
        tablet(due)
        // switched off before it was due, and on again the next morning
        app.notices.tell(app.repo.now(), due.plusHours(19))
        val text = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single().extras.getString("android.text")
        assertEquals("Still open: Yesterday at 12:00", text)
    }

    @Test fun `whoever never ticks anything off is reminded each day, and what is done then is that one`() = runBlocking {
        val first = now.minusDays(2)
        tablet(first)
        app.store.memory { it.copy(toldUntil = first.toWall()) }
        app.notices.tell(app.repo.now(), now)
        fun notice() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Today at 12:00  ·  open since ${first.toLocalDate().near(now.toLocalDate())} at 12:00", notice().extras.getString("android.text"))
        assertEquals(now.plusDays(1), nextAlarm())
        val done = shadowOf(notice().actions.single { it.title == "Done" }.actionIntent).savedIntent
        val turn = done.getStringExtra(Notices.TURN)
        assertEquals("${now.toLocalDate()} 12:00", turn)
        val id = app.repo.now().plans.single().id
        app.repo.tick(id, now, turn = turn)
        assertEquals(1, app.repo.now().entries.size)
        assertEquals(now.toLocalDate().plusDays(1), app.repo.now().plans.single().due)
    }

    @Test fun `what was put off survives a restart`() {
        tablet(now.minusDays(1))
        val plan = app.repo.library.value!!.plans.single()
        app.notices.later(plan.id)
        val at = app.store.memory.value.later.getValue(plan.id)
        alarms.scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(Intent.ACTION_BOOT_COMPLETED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        waitFor { alarms.scheduledAlarms.any { it.triggerAtMs == at } }
        // and is over once it is done
        runBlocking { repeat(2) { app.repo.tick(plan.id, LocalDateTime(now.date, LocalTime.of(23, 0))) } }
        app.notices.schedule(app.repo.library.value!!, LocalDateTime(now.date, LocalTime.of(23, 0)))
        assertEquals(emptyMap<Long, Long>(), app.store.memory.value.later)
        assertTrue(alarms.scheduledAlarms.none { it.triggerAtMs == at })
    }

    @Test fun `done in the notification ticks it off`() {
        val due = now.plusDays(2)
        tablet(due)
        val plan = app.repo.library.value!!.plans.single()
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(Notices.DONE).setData("noteket:${plan.id}".toUri()))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        waitFor { app.repo.library.value!!.entries.size == 1 }
        assertNotEquals(plan.due, app.repo.library.value!!.plans.single().due)
    }

    @Test fun `in an hour it is told again, but not if it was done meanwhile`() {
        tablet(now.minusDays(1))
        val plan = app.repo.library.value!!.plans.single()
        fun again() {
            app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(Notices.AGAIN).setData("noteket:${plan.id}".toUri()))
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        again()
        waitFor { shown == listOf("Mimi: Tablet") }
        // yesterday's, and then today's
        runBlocking { repeat(2) { app.repo.tick(plan.id, LocalDateTime(now.date, LocalTime.of(23, 0))) } }
        val next = app.repo.library.value!!.plans.single()
        assertEquals(now.toLocalDate().plusDays(1), next.due)
        // its time has not come yet, although the plan is still open
        assertEquals(true to false, next.open to app.notices.isUp(next, LocalDateTime(now.date, LocalTime.of(23, 0))))
        assertEquals(true, app.notices.isUp(next, next.due.atTime(12, 0)))
    }

    @Test fun `a journey through time zones does not silence it`() = runBlocking {
        val due = now.plusDays(2)
        tablet(due)
        app.notices.tell(app.repo.now(), due.plusHours(9))
        app.notices.done(1)
        // the clock is set back behind the time up to which all was told; the next reminders must still come
        app.notices.schedule(app.repo.now(), due.minusHours(1))
        assertEquals(due, nextAlarm())
    }
}
