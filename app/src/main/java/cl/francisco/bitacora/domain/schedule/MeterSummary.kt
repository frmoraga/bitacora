package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.MeterReading
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The meter of an item: current value, date of the last reading and average use (RF-17), and
 * whether it asks for a new reading (RF-18).
 */
data class MeterSummary(
    val unit: String,
    /** Newest first. */
    val readings: List<MeterReading>,
    val usage: MeterProjection.Usage?,
    val needsUpdate: Boolean,
) {
    val last: MeterReading? get() = readings.firstOrNull()

    companion object {
        const val STALE_AFTER_DAYS = 30L

        /** No reading yet, or the last one is more than 30 days old. */
        fun isStale(last: MeterReading?, today: LocalDate): Boolean =
            last == null || ChronoUnit.DAYS.between(last.date, today) > STALE_AFTER_DAYS

        /**
         * [byMeterPending] tells whether the item has a pending automatic reminder of a task that
         * repeats by meter: only then does an old reading matter.
         */
        fun of(unit: String, readings: Collection<MeterReading>, byMeterPending: Boolean, today: LocalDate): MeterSummary {
            val newestFirst = MeterProjection.sorted(readings).asReversed()
            return MeterSummary(
                unit = unit,
                readings = newestFirst,
                usage = MeterProjection.usage(readings),
                needsUpdate = byMeterPending && isStale(newestFirst.firstOrNull(), today),
            )
        }
    }
}
