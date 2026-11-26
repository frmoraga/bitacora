package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.TimeInterval
import java.time.LocalDate

/** Next due date by time (SPEC §5.1) and next due meter value (SPEC §5.2). */
object DueDateCalculator {

    /** Latest entry first: higher date, then higher `createdAt`, then higher id. */
    private val ENTRY_ORDER: Comparator<Entry> =
        compareBy<Entry> { it.date }.thenBy { it.createdAt }.thenBy { it.id }

    /**
     * Adds [interval] with java.time, which clamps to the last valid day of the month:
     * 31-08-2026 + 6 months = 28-02-2027.
     */
    fun plus(date: LocalDate, interval: TimeInterval): LocalDate {
        val amount = interval.value.toLong()
        return when (interval.unit) {
            IntervalUnit.DAYS -> date.plusDays(amount)
            IntervalUnit.WEEKS -> date.plusWeeks(amount)
            IntervalUnit.MONTHS -> date.plusMonths(amount)
            IntervalUnit.YEARS -> date.plusYears(amount)
        }
    }

    /** The entry with the highest date; ties go to the most recently created one. */
    fun lastEntry(entries: Collection<Entry>): Entry? = entries.maxWithOrNull(ENTRY_ORDER)

    fun dueDate(lastEntry: Entry, interval: TimeInterval?): LocalDate? =
        interval?.let { plus(lastEntry.date, it) }

    /**
     * `reading of the last entry + meter interval`. When that entry has no reading, uses the
     * latest reading of the item dated on or before the entry. Null when there is none.
     */
    fun dueMeter(lastEntry: Entry, meterInterval: Long?, itemReadings: Collection<MeterReading>): Long? {
        if (meterInterval == null) return null
        val base = itemReadings.firstOrNull { it.entryId == lastEntry.id }
            ?: MeterProjection.sorted(itemReadings).lastOrNull { !it.date.isAfter(lastEntry.date) }
        return base?.let { it.value + meterInterval }
    }
}
