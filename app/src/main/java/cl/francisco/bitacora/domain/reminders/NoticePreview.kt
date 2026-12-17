package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.schedule.DueDateCalculator
import java.time.LocalDate
import java.time.LocalTime

/**
 * What the task form says about when it will notify (SPEC §9, "Actividad"): "Te avisaré el
 * 12-03-2027 (7 días antes) y el 19-03-2027, a las 09:00. Si se te pasa, …".
 */
sealed interface NoticePreview {
    /** It does not repeat: nothing automatic. */
    data object NoRepetition : NoticePreview

    /** It repeats but "Recordarme" is off. */
    data object RemindersOff : NoticePreview

    data class Scheduled(
        /** The next date by time; null when it repeats only by meter (it depends on the pace of use). */
        val due: LocalDate?,
        /** The task has no entries yet: [due] assumes it is done today. */
        val fromToday: Boolean,
        val advanceDays: Int,
        /** Also repeats by meter, whichever comes first; null otherwise. */
        val meterInterval: Long?,
        /** Days between repeated overdue notices; 0 means it is notified once and not again. */
        val overdueRepeatDays: Int,
        val notifyTime: LocalTime,
        val today: LocalDate,
    ) : NoticePreview {
        /** The advance notice; null when it is notified on the day only. */
        val advanceOn: LocalDate? get() = due?.takeIf { advanceDays > 0 }?.minusDays(advanceDays.toLong())

        val timing: Timing
            get() {
                val date = due ?: return Timing.BY_METER
                return when {
                    date.isBefore(today) -> Timing.OVERDUE
                    date == today -> Timing.TODAY
                    advanceOn?.isAfter(today) == true -> Timing.AHEAD
                    advanceDays > 0 -> Timing.IN_ADVANCE_WINDOW
                    else -> Timing.AHEAD
                }
            }
    }

    enum class Timing {
        /** Before the advance notice (or before the day, with no advance notice). */
        AHEAD,

        /** The advance window is already open: the day itself is what is left. */
        IN_ADVANCE_WINDOW,
        TODAY,
        OVERDUE,

        /** Repeats only by meter: no date to show. */
        BY_METER,
    }

    companion object {
        /**
         * @param lastEntry the date of the task's last entry; null when it has none.
         * @param settingsOverdueRepeatDays `r` from Settings, used when [repeatOverdue] is on.
         */
        fun of(
            recurrence: Recurrence,
            remindersEnabled: Boolean,
            advanceDays: Int,
            repeatOverdue: Boolean,
            lastEntry: LocalDate?,
            today: LocalDate,
            settingsOverdueRepeatDays: Int,
            notifyTime: LocalTime,
        ): NoticePreview {
            if (!recurrence.repeats) return NoRepetition
            if (!remindersEnabled) return RemindersOff
            val base = lastEntry ?: today
            return Scheduled(
                due = recurrence.time?.let { DueDateCalculator.plus(base, it) },
                fromToday = lastEntry == null,
                advanceDays = advanceDays,
                meterInterval = recurrence.meter,
                overdueRepeatDays = if (repeatOverdue) settingsOverdueRepeatDays.coerceAtLeast(0) else 0,
                notifyTime = notifyTime,
                today = today,
            )
        }
    }
}
