package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.MeterReading
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Projects when a meter value will be reached from the item's readings (SPEC §5.3). */
object MeterProjection {
    const val WINDOW_DAYS = 365L
    const val MIN_SPAN_DAYS = 14L

    /** By date; on the same date the higher value goes last. */
    private val READING_ORDER: Comparator<MeterReading> =
        compareBy<MeterReading> { it.date }.thenBy { it.value }.thenBy { it.id }

    fun sorted(readings: Collection<MeterReading>): List<MeterReading> = readings.sortedWith(READING_ORDER)

    /** Usage between two readings, the base of the projection. */
    data class Usage(val first: MeterReading, val last: MeterReading) {
        val spanDays: Long = ChronoUnit.DAYS.between(first.date, last.date)
        val increase: Long = last.value - first.value

        /** Units per day with decimals, e.g. 29.83 km/day. */
        val perDay: Double get() = increase.toDouble() / spanDays
    }

    /**
     * Steps 1 to 4: readings of the 365 days up to the last one (plus the latest one before that
     * window when there are fewer than 2). Null when there are fewer than 2 readings, they span
     * less than 14 days or the value did not go up.
     */
    fun usage(readings: Collection<MeterReading>): Usage? {
        val ordered = sorted(readings)
        if (ordered.size < 2) return null
        val last = ordered.last()
        val windowStart = last.date.minusDays(WINDOW_DAYS)
        val inWindow = ordered.filter { !it.date.isBefore(windowStart) }
        val set = if (inWindow.size >= 2) {
            inWindow
        } else {
            listOfNotNull(ordered.lastOrNull { it.date.isBefore(windowStart) }) + inWindow
        }
        if (set.size < 2) return null
        val usage = Usage(first = set.first(), last = last)
        if (usage.spanDays < MIN_SPAN_DAYS || usage.increase <= 0) return null
        return usage
    }

    /**
     * Date on which the meter reaches [dueMeter].
     *
     * Step 5 (the value was already reached) is a fact rather than a projection, so it applies
     * even when there is no usage rate: the date is the first reading that reached [dueMeter].
     * Otherwise (step 6) `last.date + ceil((dueMeter - last.value) / rate)` days, computed with
     * integers so the rounding is exact. Null when no projection is possible.
     */
    fun meterDate(readings: Collection<MeterReading>, dueMeter: Long): LocalDate? {
        val ordered = sorted(readings)
        val last = ordered.lastOrNull() ?: return null
        if (last.value >= dueMeter) return ordered.first { it.value >= dueMeter }.date
        val usage = usage(ordered) ?: return null
        val remaining = dueMeter - last.value
        val days = ceilDiv(remaining * usage.spanDays, usage.increase)
        return last.date.plusDays(days)
    }

    /**
     * Meter value expected on [date]: [last] plus the usage rate for the days since, rounded down.
     * Without a rate, or on the reading's own date, it is the reading itself. Consistent with
     * [meterDate]: the estimate reaches the due value exactly on the projected date.
     */
    fun estimate(last: MeterReading, usage: Usage?, date: LocalDate): Long {
        val days = ChronoUnit.DAYS.between(last.date, date)
        if (usage == null || days <= 0) return last.value
        return last.value + usage.increase * days / usage.spanDays
    }

    /** Ceiling division for positive operands (Math.ceilDiv needs API 35+). */
    private fun ceilDiv(dividend: Long, divisor: Long): Long = (dividend + divisor - 1) / divisor
}
