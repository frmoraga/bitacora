package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class NoticeType {
    /** Before the effective date, once the advance window opens. */
    ADVANCE,
    DUE_TODAY,
    OVERDUE,
}

data class PlannedNotice(val upcoming: UpcomingReminder, val type: NoticeType)

/**
 * Decides which day-based notices to post today (SPEC §5.8). Runs once a day; after posting, the
 * caller stores `lastNotifiedOn = today`. A phone that was off for several days gets a single
 * notice, not one per missed day.
 */
object NoticePlanner {

    fun plan(
        today: LocalDate,
        reminders: Collection<UpcomingReminder>,
        settings: AppSettings,
    ): List<PlannedNotice> = reminders.mapNotNull { upcoming ->
        if (upcoming.item.archived) return@mapNotNull null
        noticeFor(today, upcoming.reminder, upcoming.due.date, overdueRepeatDays(upcoming, settings))
            ?.let { PlannedNotice(upcoming, it) }
    }

    /**
     * `r` of SPEC §5.8: the one from Settings, except for the automatic reminder of a task whose
     * "Si se me pasa" says not to notify again. Manual reminders always follow Settings.
     */
    fun overdueRepeatDays(upcoming: UpcomingReminder, settings: AppSettings): Int =
        if (upcoming.reminder.source == ReminderSource.AUTO && upcoming.task?.repeatOverdue == false) {
            0
        } else {
            settings.overdueRepeatDays
        }

    /**
     * Evaluates the rules in order; the first one that applies wins.
     *
     * @param effectiveDate `d`; reminders without one are never notified.
     * @param overdueRepeatDays `r`, days between overdue notices (0 = do not repeat).
     */
    fun noticeFor(
        today: LocalDate,
        reminder: Reminder,
        effectiveDate: LocalDate?,
        overdueRepeatDays: Int,
    ): NoticeType? {
        if (!reminder.isPending) return null
        val d = effectiveDate ?: return null
        val a = reminder.advanceDays.toLong()
        val w = d.minusDays(a)
        val last = reminder.lastNotifiedOn
        val snoozed = reminder.snoozedUntil

        // 1. Still snoozed.
        if (snoozed != null && snoozed.isAfter(today)) return null
        // 2. The advance window has not opened yet.
        if (today.isBefore(w)) return null
        // 3. Snooze just ended and nothing was posted since.
        if (snoozed != null && (last == null || last.isBefore(snoozed))) return typeFor(today, d)
        // 4. Advance notice.
        if (!today.isBefore(w) && today.isBefore(d) && a > 0 && (last == null || last.isBefore(w))) {
            return NoticeType.ADVANCE
        }
        // 5. Due today.
        if (today == d && (last == null || last.isBefore(d))) return NoticeType.DUE_TODAY
        // 6. Overdue and not notified since it became due; recovers a missed notice.
        if (today.isAfter(d) && (last == null || last.isBefore(d))) return NoticeType.OVERDUE
        // 7. Repeated overdue notice every r days.
        if (today.isAfter(d) && overdueRepeatDays > 0 && last != null &&
            ChronoUnit.DAYS.between(last, today) >= overdueRepeatDays
        ) {
            return NoticeType.OVERDUE
        }
        return null
    }

    private fun typeFor(today: LocalDate, d: LocalDate): NoticeType = when {
        today.isBefore(d) -> NoticeType.ADVANCE
        today == d -> NoticeType.DUE_TODAY
        else -> NoticeType.OVERDUE
    }
}
