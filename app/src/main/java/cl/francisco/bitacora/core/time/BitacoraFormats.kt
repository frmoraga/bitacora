package cl.francisco.bitacora.core.time

import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Locale-fixed formats from SPEC §5.10: dates as 19-05-2027, times as 15:30 and numbers with a
 * dot as thousands separator (45.400). Relative texts ("en 3 días") need plurals, so they live
 * with the UI resources.
 */
object BitacoraFormats {
    val LOCALE: Locale = Locale.forLanguageTag("es-CL")

    private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy", LOCALE)
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", LOCALE)
    private val MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", LOCALE)

    fun shortDate(date: LocalDate): String = SHORT_DATE.format(date)

    /** "noviembre 2026", the month headers of the history (section 9). */
    fun monthYear(month: YearMonth): String = MONTH_YEAR.format(month)

    fun time(time: LocalTime): String = TIME.format(time)

    /** NumberFormat is not thread safe, so each call gets its own instance. */
    fun number(value: Long): String = NumberFormat.getIntegerInstance(LOCALE).format(value)

    /** "29,8" with up to [maxFractionDigits] decimals and no trailing zeros. */
    fun decimal(value: Double, maxFractionDigits: Int): String =
        NumberFormat.getNumberInstance(LOCALE).apply { maximumFractionDigits = maxFractionDigits }.format(value)
}
