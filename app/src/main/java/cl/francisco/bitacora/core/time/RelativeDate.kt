package cl.francisco.bitacora.core.time

import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * A date relative to today, as in SPEC §5.10: "hoy", "mañana", "en 3 días", "hace 2 meses".
 * Pure so it can be tested; the texts (with plurals) live in strings.xml.
 */
sealed interface RelativeDate {
    data object Today : RelativeDate

    data object Tomorrow : RelativeDate

    data object Yesterday : RelativeDate

    /** Under 30 days away. */
    data class Days(val count: Int, val past: Boolean) : RelativeDate

    /** From 30 days up to a year away. */
    data class Months(val count: Int, val past: Boolean) : RelativeDate

    data class Years(val count: Int, val past: Boolean) : RelativeDate

    companion object {
        fun between(today: LocalDate, date: LocalDate): RelativeDate {
            val days = ChronoUnit.DAYS.between(today, date)
            val past = days < 0
            return when {
                days == 0L -> Today
                days == 1L -> Tomorrow
                days == -1L -> Yesterday
                abs(days) < 30 -> Days(abs(days).toInt(), past)
                else -> {
                    val months = if (past) Period.between(date, today) else Period.between(today, date)
                    val totalMonths = months.toTotalMonths().coerceAtLeast(1)
                    if (totalMonths < 12) {
                        Months(totalMonths.toInt(), past)
                    } else {
                        Years((totalMonths / 12).toInt(), past)
                    }
                }
            }
        }
    }
}
