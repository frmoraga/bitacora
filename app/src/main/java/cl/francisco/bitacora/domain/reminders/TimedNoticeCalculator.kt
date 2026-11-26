package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** What to do with the exact-time alarm of a reminder (SPEC §5.11). */
sealed interface TimedNoticeDecision {
    data class ScheduleAt(val at: Instant) : TimedNoticeDecision

    /** The notice time already passed but the reminder's time has not: notify right away. */
    data object NotifyNow : TimedNoticeDecision

    /** No exact notice: no time, already sent, done, archived, snoozed past its date or too late. */
    data object Cancel : TimedNoticeDecision
}

/**
 * Exact-time notices of manual reminders with a time (SPEC §5.11). The day-based notices of
 * [NoticePlanner] still apply; this adds one notice at `date + time - advanceMinutes`, computed in
 * the phone's current zone. A local time that does not exist (daylight saving gap) moves forward.
 */
object TimedNoticeCalculator {

    fun dueAt(reminder: Reminder, zone: ZoneId): Instant? {
        val date = reminder.dueDate ?: return null
        val time = reminder.dueTime ?: return null
        return ZonedDateTime.of(date, time, zone).toInstant()
    }

    fun noticeAt(reminder: Reminder, zone: ZoneId): Instant? {
        val due = dueAt(reminder, zone) ?: return null
        val minutes = (reminder.advanceMinutes ?: Reminder.DEFAULT_ADVANCE_MINUTES).toLong()
        return due.minus(Duration.ofMinutes(minutes))
    }

    fun decide(reminder: Reminder, itemArchived: Boolean, now: Instant, zone: ZoneId): TimedNoticeDecision {
        if (reminder.source != ReminderSource.MANUAL || !reminder.isPending || itemArchived) return TimedNoticeDecision.Cancel
        // Sent once only.
        if (reminder.timedNotifiedAt != null) return TimedNoticeDecision.Cancel
        val date = reminder.dueDate ?: return TimedNoticeDecision.Cancel
        // Snoozing it beyond its date cancels the exact notice.
        if (reminder.snoozedUntil?.isAfter(date) == true) return TimedNoticeDecision.Cancel
        val notice = noticeAt(reminder, zone) ?: return TimedNoticeDecision.Cancel
        val due = dueAt(reminder, zone) ?: return TimedNoticeDecision.Cancel
        return when {
            now.isBefore(notice) -> TimedNoticeDecision.ScheduleAt(notice)
            // The phone was off at the notice time and came back before the reminder's time.
            now.isBefore(due) -> TimedNoticeDecision.NotifyNow
            else -> TimedNoticeDecision.Cancel
        }
    }
}
