@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.remind

import at.linuxio.noteket.Reminders
import at.linuxio.noteket.data.Library
import at.linuxio.noteket.data.Store
import at.linuxio.noteket.logic.Moment
import at.linuxio.noteket.logic.current
import at.linuxio.noteket.logic.headline
import at.linuxio.noteket.logic.isUp
import at.linuxio.noteket.logic.moments
import at.linuxio.noteket.logic.needsForm
import at.linuxio.noteket.logic.now
import at.linuxio.noteket.logic.text
import at.linuxio.noteket.logic.turn
import at.linuxio.noteket.phone.Guard
import at.linuxio.noteket.phone.millis
import at.linuxio.noteket.phone.onMain
import at.linuxio.noteket.phone.warn
import at.linuxio.noteket.ui.Order
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import platform.Foundation.NSDateComponents
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionForeground
import platform.UserNotifications.UNNotificationActionOptionNone
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionNone
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNNotificationTrigger
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

/**
 * An iPhone does not wake an app for an alarm. So everything that is to be told is handed over beforehand, and anew after
 * each change: the next [MOST], because the phone keeps no more than 64 for an app.
 */
class IosNotices(private val store: Store) : Reminders {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    // until the phone has answered nobody is told that something is wrong
    @Volatile private var may = true

    private val guard = Guard()
    /** The names of all that may wait at the phone. */
    private var wanted = emptySet<String>()

    init {
        val later = UNNotificationAction.actionWithIdentifier(LATER, "In an hour", UNNotificationActionOptionNone)
        fun kind(name: String, done: UNNotificationAction) =
            UNNotificationCategory.categoryWithIdentifier(name, listOf(done, later), emptyList<String>(), "Something is due", UNNotificationCategoryOptionNone)
        center.setNotificationCategories(setOf(
            kind(PLAN, UNNotificationAction.actionWithIdentifier(DONE, "Done", UNNotificationActionOptionNone)),
            // there is something to be written down: that needs the app
            kind(FORM, UNNotificationAction.actionWithIdentifier(DONE, "Done", UNNotificationActionOptionForeground)),
            UNNotificationCategory.categoryWithIdentifier(OTHER, emptyList<UNNotificationAction>(), emptyList<String>(), "Something is due", UNNotificationCategoryOptionNone),
        ))
        look { }
    }

    override fun allowed() = may

    override fun look(then: (Boolean) -> Unit) = center.getNotificationSettingsWithCompletionHandler { settings ->
        may = settings?.authorizationStatus in setOf(UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral)
        onMain { then(may) }
    }

    private fun content(library: Library, moment: Moment) = UNMutableNotificationContent().apply {
        val plan = library.plan(moment.planId)?.takeIf { moment.tag.startsWith("plan-") }
        val (order, id) = when {
            plan != null -> Order.PLAN to plan.id
            moment.petId != null -> Order.PET to moment.petId
            else -> Order.FOOD to (moment.tag.substringAfter('-').toLongOrNull() ?: 0)
        }
        setTitle(moment.title)
        setBody(moment.text)
        setSound(UNNotificationSound.defaultSound)
        // those about the same thing lie on each other
        setThreadIdentifier(moment.tag)
        setCategoryIdentifier(if (plan == null) OTHER else if (needsForm(plan.kind)) FORM else PLAN)
        setUserInfo(mapOf<Any?, Any>("order" to order.name, "id" to id.toString(), "turn" to (moment.turn ?: plan?.turn.orEmpty())))
    }

    private fun add(name: String, content: UNMutableNotificationContent, trigger: UNNotificationTrigger?) =
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(name, content, trigger)) { if (it != null) warn("cannot remind: ${it.localizedDescription}") }

    /** By the clock on the wall, so that a tablet at eight is one at eight in another country too. */
    private fun at(time: LocalDateTime) = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(
        NSDateComponents().apply {
            year = time.year.toLong(); month = time.month.number.toLong(); day = time.day.toLong()
            hour = time.hour.toLong(); minute = time.minute.toLong(); second = time.second.toLong()
        }, false,
    )

    /** After every change, and whenever the app runs. */
    fun schedule(library: Library, now: LocalDateTime = LocalDateTime.now()) {
        val settings = store.settings.value
        val up = library.plans.filter { it.isUp(settings.remindAt, now) }.map { "plan-${it.id}" }.toSet()
        // what is only told if nobody ticks off the one before must not push out an appointment
        val next = library.moments(settings.remindAt, settings.birthdays, now).sortedBy { it.ahead }.take(MOST).associateBy { "${it.tag}@${it.at}" }
        guard.hold {
            wanted = next.keys + up.map { AGAIN + it.removePrefix("plan-") }
            for ((name, moment) in next) add(name, content(library, moment), at(moment.at))
        }
        // What is not due any more, or not at that time; what stays was only written over. The phone answers later, and by then
        // something else may be wanted: so it is compared with what is wanted then.
        center.getPendingNotificationRequestsWithCompletionHandler { all ->
            guard.hold {
                val old = all.orEmpty().filterIsInstance<UNNotificationRequest>().map { it.identifier }.filter { it !in wanted }
                if (old.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(old)
            }
        }
        clear { it.startsWith("plan-") && it !in up }
    }

    /** Takes away what is on the screen about something. */
    private fun clear(which: (String) -> Boolean) = center.getDeliveredNotificationsWithCompletionHandler { all ->
        val gone = all.orEmpty().filterIsInstance<UNNotification>().map { it.request }.filter { which(it.content.threadIdentifier) }.map { it.identifier }
        if (gone.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(gone)
    }

    override fun done(planId: Long) {
        clear { it == "plan-$planId" }
        center.removePendingNotificationRequestsWithIdentifiers(listOf("$AGAIN$planId"))
    }

    fun later(library: Library, planId: Long) = tell(library, planId, UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(3600.0, false))

    /** The turn that was answered was over already: if another one is open, it is said which. */
    fun again(library: Library, planId: Long) {
        if (library.plan(planId)?.isUp(store.settings.value.remindAt, LocalDateTime.now()) == true) tell(library, planId, null)
    }

    /** At once without a [trigger]. */
    private fun tell(library: Library, planId: Long, trigger: UNNotificationTrigger?) {
        val plan = library.plan(planId) ?: return
        val at = LocalDateTime.now()
        val turn = plan.current(at)
        val moment = Moment(at, "plan-$planId", library.headline(plan), library.text(turn, at, plan), plan.petId, planId, turn.turn)
        add("$AGAIN$planId", content(library, moment), trigger)
    }

    /** Only after some days: a stick may just have been pulled out. */
    fun backupTrouble() {
        val memory = store.memory.value
        if (memory.backupError.isEmpty() || millis() - memory.backupErrorSince < 2 * 24 * 3600_000L) return
        val content = UNMutableNotificationContent().apply {
            setTitle("Backups do not work")
            setBody(memory.backupError)
            setThreadIdentifier("backup")
            setUserInfo(mapOf<Any?, Any>("order" to Order.BACKUP.name, "id" to "0"))
        }
        add("backup", content, null)
    }

    companion object {
        const val MOST = 60
        const val DONE = "done"
        const val LATER = "later"
        private const val PLAN = "plan"
        private const val FORM = "form"
        private const val OTHER = "other"
        private const val AGAIN = "again-"
    }
}
