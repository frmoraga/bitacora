package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import java.time.LocalDate

/**
 * When a reminder is due. [date] is the effective date: the earliest of the date by time and the
 * projected date by meter (SPEC §5.4). Null means "Sin fecha estimada".
 */
data class EffectiveDue(
    val date: LocalDate?,
    val timeDate: LocalDate? = null,
    val meterDate: LocalDate? = null,
    val dueMeter: Long? = null,
    /** Latest reading of the item (automatic reminders only). */
    val lastReading: MeterReading? = null,
    val usage: MeterProjection.Usage? = null,
) {
    val currentMeter: Long? get() = lastReading?.value

    /** True when the meter projection is what makes the reminder due first. */
    val meterWins: Boolean
        get() = meterDate != null && (timeDate == null || meterDate.isBefore(timeDate))

    /** What the meter should read on [today]; see [MeterProjection.estimate]. */
    fun estimatedMeter(today: LocalDate): Long? = lastReading?.let { MeterProjection.estimate(it, usage, today) }

    /** True when [estimatedMeter] goes beyond the last reading by the usage rate. */
    fun isMeterEstimated(today: LocalDate): Boolean {
        val last = lastReading ?: return false
        return usage != null && today.isAfter(last.date)
    }

    /** Units left on [today] until [dueMeter], e.g. "faltan ~600 km". Zero or negative once reached. */
    fun remainingMeter(today: LocalDate): Long? {
        val target = dueMeter ?: return null
        return estimatedMeter(today)?.let { target - it }
    }
}

object EffectiveDateCalculator {

    /** [itemReadings] are the meter readings of the reminder's item; ignored for manual ones. */
    fun calculate(reminder: Reminder, itemReadings: Collection<MeterReading>): EffectiveDue {
        if (reminder.source == ReminderSource.MANUAL) {
            return EffectiveDue(date = reminder.dueDate, timeDate = reminder.dueDate)
        }
        val dueMeter = reminder.dueMeter
        val meterDate = dueMeter?.let { MeterProjection.meterDate(itemReadings, it) }
        val timeDate = reminder.dueDate
        val effective = listOfNotNull(timeDate, meterDate).minOrNull()
        return EffectiveDue(
            date = effective,
            timeDate = timeDate,
            meterDate = meterDate,
            dueMeter = dueMeter,
            lastReading = MeterProjection.sorted(itemReadings).lastOrNull(),
            usage = MeterProjection.usage(itemReadings),
        )
    }
}
