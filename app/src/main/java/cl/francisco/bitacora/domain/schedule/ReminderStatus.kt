package cl.francisco.bitacora.domain.schedule

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Visible status of a reminder (SPEC §5.7), always shown with text and not only color.
 * Snoozing does not change it: it depends only on the effective date.
 */
enum class ReminderStatus {
    /** Today is after the effective date. Critical color. */
    OVERDUE,

    /** Due today. Warning color. */
    DUE_TODAY,

    /** Due within max(advance days, 7) days. Warning color. */
    SOON,

    /** Any other case with a date. Neutral color. */
    UP_TO_DATE,

    /** Effective date unknown ("Sin fecha estimada"). Neutral color. */
    NO_ESTIMATE,
    ;

    /** Snoozing is offered only for these (RF-14). */
    val canSnooze: Boolean get() = this == SOON || this == DUE_TODAY || this == OVERDUE

    companion object {
        const val MIN_SOON_DAYS = 7

        fun of(effectiveDate: LocalDate?, today: LocalDate, advanceDays: Int): ReminderStatus {
            if (effectiveDate == null) return NO_ESTIMATE
            val daysLeft = ChronoUnit.DAYS.between(today, effectiveDate)
            return when {
                daysLeft < 0 -> OVERDUE
                daysLeft == 0L -> DUE_TODAY
                daysLeft <= maxOf(advanceDays, MIN_SOON_DAYS) -> SOON
                else -> UP_TO_DATE
            }
        }
    }
}
