package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import java.time.Instant
import java.time.LocalDate

/** Posts notices on the phone. Implemented with Android notifications outside the domain. */
interface NoticePublisher {
    /** False when the user blocked notifications: then nothing is posted nor marked as sent. */
    fun canPublish(): Boolean

    fun publishDayNotices(notices: List<PlannedNotice>, today: LocalDate)

    /** The exact-time notice of a reminder with a time (SPEC §5.11). */
    fun publishTimedNotice(upcoming: UpcomingReminder, now: Instant)
}

/**
 * Told after a transaction changed, completed, snoozed or deleted reminders: their visible
 * notification goes away and their exact-time alarm is rescheduled (SPEC §8).
 */
interface ReminderChangeListener {
    suspend fun onRemindersChanged(reminderIds: Set<Long>)
}
