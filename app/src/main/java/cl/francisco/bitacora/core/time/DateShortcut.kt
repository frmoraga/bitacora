package cl.francisco.bitacora.core.time

import java.time.LocalDate

/** Quick dates for "Recordar una vez el…" (RF-09): 1 week, 1, 3 and 6 months and 1 year. */
enum class DateShortcut {
    ONE_WEEK,
    ONE_MONTH,
    THREE_MONTHS,
    SIX_MONTHS,
    ONE_YEAR,
    ;

    fun from(date: LocalDate): LocalDate = when (this) {
        ONE_WEEK -> date.plusWeeks(1)
        ONE_MONTH -> date.plusMonths(1)
        THREE_MONTHS -> date.plusMonths(3)
        SIX_MONTHS -> date.plusMonths(6)
        ONE_YEAR -> date.plusYears(1)
    }
}
