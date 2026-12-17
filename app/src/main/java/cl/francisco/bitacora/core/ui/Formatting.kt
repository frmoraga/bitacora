package cl.francisco.bitacora.core.ui

import android.content.res.Resources
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.insert
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.time.RelativeDate
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.EffectiveDue
import cl.francisco.bitacora.domain.schedule.MeterProjection
import cl.francisco.bitacora.domain.schedule.MeterSummary
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

// UI texts for dates and amounts (SPEC §5.10). Formats are fixed to es-CL.

fun Resources.relativeDate(date: LocalDate, today: LocalDate): String =
    when (val relative = RelativeDate.between(today, date)) {
        RelativeDate.Today -> getString(R.string.relative_today)
        RelativeDate.Tomorrow -> getString(R.string.relative_tomorrow)
        RelativeDate.Yesterday -> getString(R.string.relative_yesterday)
        is RelativeDate.Days -> plural(
            if (relative.past) R.plurals.relative_days_ago else R.plurals.relative_in_days,
            relative.count,
        )
        is RelativeDate.Months -> plural(
            if (relative.past) R.plurals.relative_months_ago else R.plurals.relative_in_months,
            relative.count,
        )
        is RelativeDate.Years -> plural(
            if (relative.past) R.plurals.relative_years_ago else R.plurals.relative_in_years,
            relative.count,
        )
    }

/** "19-11-2026 · hoy". */
fun Resources.dateWithRelative(date: LocalDate, today: LocalDate): String =
    getString(R.string.format_date_relative, BitacoraFormats.shortDate(date), relativeDate(date, today))

/** "$42.990". */
fun Resources.clp(amount: Long): String = getString(R.string.format_clp, BitacoraFormats.number(amount))

/** "840 KB" below a megabyte, "2,4 MB" from there. */
fun Resources.fileSizeText(bytes: Long): String {
    if (bytes < BYTES_PER_MB) {
        val kilobytes = ((bytes + BYTES_PER_KB - 1) / BYTES_PER_KB).coerceAtLeast(1)
        return getString(R.string.format_size_kb, BitacoraFormats.number(kilobytes))
    }
    return getString(R.string.format_size_mb, BitacoraFormats.decimal(bytes.toDouble() / BYTES_PER_MB, 1))
}

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024

/**
 * When a reminder is due: "en 12 días · 01-12-2026". With a time, "mañana · 15:30" when it is
 * yesterday, today or tomorrow, otherwise "en 12 días · 01-12-2026 · 15:30".
 */
fun Resources.dueText(date: LocalDate, time: LocalTime?, today: LocalDate): String {
    val relative = relativeDate(date, today)
    val days = abs(ChronoUnit.DAYS.between(today, date))
    return when {
        time == null -> getString(R.string.format_two_parts, relative, BitacoraFormats.shortDate(date))
        days <= 1 -> getString(R.string.format_two_parts, relative, BitacoraFormats.time(time))
        else -> getString(
            R.string.format_three_parts,
            relative,
            BitacoraFormats.shortDate(date),
            BitacoraFormats.time(time),
        )
    }
}

/**
 * The date of a widget row (section 9): "vencido hace 3 días", "en 12 días" and, with a time,
 * "hoy · 15:30" when it is yesterday, today or tomorrow.
 */
fun Resources.widgetDueText(date: LocalDate, time: LocalTime?, today: LocalDate): String {
    val relative = relativeDate(date, today)
    val text = if (date.isBefore(today)) getString(R.string.widget_overdue, relative) else relative
    val days = abs(ChronoUnit.DAYS.between(today, date))
    return if (time != null && days <= 1) getString(R.string.format_two_parts, text, BitacoraFormats.time(time)) else text
}

/** With the app lock on: "2 vencidos · 1 para hoy", or "Nada vencido ni para hoy". */
fun Resources.widgetLockedText(overdue: Int, dueToday: Int): String = when {
    overdue == 0 && dueToday == 0 -> getString(R.string.widget_locked_none)
    dueToday == 0 -> getQuantityString(R.plurals.widget_locked_overdue, overdue, overdue)
    overdue == 0 -> getQuantityString(R.plurals.widget_locked_today, dueToday, dueToday)
    else -> getString(
        R.string.format_two_parts,
        getQuantityString(R.plurals.widget_locked_overdue, overdue, overdue),
        getQuantityString(R.plurals.widget_locked_today, dueToday, dueToday),
    )
}

/** "Cada 6 meses", "Cada 10.000 km" or "Cada 6 meses o 10.000 km". Null if it does not repeat. */
fun Resources.recurrenceText(recurrence: Recurrence, meterUnit: String?): String? {
    val time = recurrence.time?.let { everyText(it) }
    val meter = recurrence.meter?.let { meterText(it, meterUnit) }
    return when {
        time != null && meter != null -> getString(R.string.recurrence_time_or_meter, time, meter)
        time != null -> time
        meter != null -> getString(R.string.recurrence_meter_only, meter)
        else -> null
    }
}

/**
 * "Cada 3 meses · aviso 7 días antes" (item detail and Punto de partida). Null if it does not
 * repeat.
 */
fun Resources.taskScheduleText(
    recurrence: Recurrence,
    meterUnit: String?,
    advanceDays: Int,
    remindersEnabled: Boolean = true,
): String? {
    val every = recurrenceText(recurrence, meterUnit) ?: return null
    val notice = when {
        !remindersEnabled -> getString(R.string.task_card_no_notices)
        advanceDays == 0 -> getString(R.string.task_card_advance_same_day)
        else -> plural(R.plurals.task_card_advance, advanceDays)
    }
    return getString(R.string.format_two_parts, every, notice)
}

/** "45.400 km". */
fun Resources.meterText(value: Long, unit: String?): String =
    if (unit.isNullOrBlank()) BitacoraFormats.number(value) else getString(R.string.format_meter, BitacoraFormats.number(value), unit)

/** Kilometers, hours or a unit the user wrote: texts about the meter agree with it. */
enum class MeterKind {
    KM,
    HOURS,
    OTHER,
    ;

    companion object {
        fun of(unit: String?): MeterKind = when (unit) {
            Item.METER_KM -> KM
            Item.METER_HOURS -> HOURS
            else -> OTHER
        }
    }
}

/** "Kilometraje", "Horas de uso" or "Contador": the label of a reading. */
fun Resources.meterFieldLabel(unit: String?): String = getString(
    when (MeterKind.of(unit)) {
        MeterKind.KM -> R.string.meter_label_km
        MeterKind.HOURS -> R.string.meter_label_hours
        MeterKind.OTHER -> R.string.meter_label_other
    },
)

/** "Actualizar km" (RF-16). */
fun Resources.meterUpdateLabel(unit: String?): String = getString(
    when (MeterKind.of(unit)) {
        MeterKind.KM -> R.string.meter_update_km
        MeterKind.HOURS -> R.string.meter_update_hours
        MeterKind.OTHER -> R.string.meter_update_other
    },
)

/** "~30 km/día" (RF-17): whole units from 10 a day, one decimal from 1, two below that. */
fun Resources.meterUsageText(usage: MeterProjection.Usage, unit: String?): String {
    val perDay = usage.perDay
    val decimals = when {
        perDay >= 10 -> 0
        perDay >= 1 -> 1
        else -> 2
    }
    return getString(R.string.meter_usage, BitacoraFormats.decimal(perDay, decimals), unit.orEmpty())
}

/**
 * How far the meter is from [EffectiveDue.dueMeter] on [today] (SPEC §8, "Con km"): "faltan ~600 km"
 * while it is not reached, or the value it is at once reached: "~55.900 km estimados" or
 * "55.600 km registrados". The "~" marks values estimated from the usage rate. Null without a
 * due meter or a reading.
 */
fun Resources.meterLeftText(due: EffectiveDue, unit: String?, today: LocalDate): String? {
    val remaining = due.remainingMeter(today) ?: return null
    val estimated = due.isMeterEstimated(today)
    val hours = MeterKind.of(unit) == MeterKind.HOURS
    return when {
        remaining > 0 && estimated -> getString(R.string.meter_left_approx, meterText(remaining, unit))
        remaining > 0 -> getString(R.string.meter_left, meterText(remaining, unit))
        estimated -> getString(
            if (hours) R.string.meter_estimated_fem else R.string.meter_estimated,
            meterText(due.estimatedMeter(today) ?: 0, unit),
        )
        else -> getString(
            if (hours) R.string.meter_recorded_fem else R.string.meter_recorded,
            meterText(due.currentMeter ?: 0, unit),
        )
    }
}

/** RF-18: asks for a new reading, "Actualiza el kilometraje: la última lectura es de hace 2 meses". */
fun Resources.meterStaleText(last: LocalDate?, unit: String?, today: LocalDate): String {
    val kind = MeterKind.of(unit)
    if (last == null) {
        return getString(
            when (kind) {
                MeterKind.KM -> R.string.meter_first_reading_km
                MeterKind.HOURS -> R.string.meter_first_reading_hours
                MeterKind.OTHER -> R.string.meter_first_reading_other
            },
        )
    }
    return getString(
        when (kind) {
            MeterKind.KM -> R.string.meter_stale_km
            MeterKind.HOURS -> R.string.meter_stale_hours
            MeterKind.OTHER -> R.string.meter_stale_other
        },
        relativeDate(last, today),
    )
}

/** "45.400 km · actualizado hace 12 días · ~30 km/día" (section 9, "Detalle de elemento"). */
fun Resources.meterSummaryText(meter: MeterSummary, today: LocalDate): String {
    val last = meter.last ?: return getString(R.string.meter_no_readings)
    val value = meterText(last.value, meter.unit)
    val updated = getString(R.string.meter_updated, relativeDate(last.date, today))
    val usage = meter.usage ?: return getString(R.string.format_two_parts, value, updated)
    return getString(R.string.format_three_parts, value, updated, meterUsageText(usage, meter.unit))
}

fun Resources.statusLabel(status: ReminderStatus): String = getString(
    when (status) {
        ReminderStatus.OVERDUE -> R.string.status_overdue
        ReminderStatus.DUE_TODAY -> R.string.status_due_today
        ReminderStatus.SOON -> R.string.status_soon
        ReminderStatus.UP_TO_DATE -> R.string.status_up_to_date
        ReminderStatus.NO_ESTIMATE -> R.string.status_no_estimate
    },
)

/** "días", "semanas"… agreeing with [count], for the unit chips of a repetition. */
fun Resources.intervalUnitLabel(unit: IntervalUnit, count: Int): String = getQuantityString(
    when (unit) {
        IntervalUnit.DAYS -> R.plurals.unit_days
        IntervalUnit.WEEKS -> R.plurals.unit_weeks
        IntervalUnit.MONTHS -> R.plurals.unit_months
        IntervalUnit.YEARS -> R.plurals.unit_years
    },
    count,
)

private fun Resources.everyText(interval: TimeInterval): String = plural(
    when (interval.unit) {
        IntervalUnit.DAYS -> R.plurals.recurrence_every_days
        IntervalUnit.WEEKS -> R.plurals.recurrence_every_weeks
        IntervalUnit.MONTHS -> R.plurals.recurrence_every_months
        IntervalUnit.YEARS -> R.plurals.recurrence_every_years
    },
    interval.value,
)

private fun Resources.plural(id: Int, count: Int): String = getQuantityString(id, count, count)

@Composable
fun dueTextOf(date: LocalDate, time: LocalTime?, today: LocalDate): String = LocalResources.current.dueText(date, time, today)

@Composable
fun recurrenceTextOf(recurrence: Recurrence, meterUnit: String?): String? =
    LocalResources.current.recurrenceText(recurrence, meterUnit)

@Composable
fun taskScheduleTextOf(recurrence: Recurrence, meterUnit: String?, advanceDays: Int, remindersEnabled: Boolean = true): String? =
    LocalResources.current.taskScheduleText(recurrence, meterUnit, advanceDays, remindersEnabled)

@Composable
fun statusLabelOf(status: ReminderStatus): String = LocalResources.current.statusLabel(status)

@Composable
fun meterTextOf(value: Long, unit: String?): String = LocalResources.current.meterText(value, unit)

@Composable
fun meterFieldLabelOf(unit: String?): String = LocalResources.current.meterFieldLabel(unit)

@Composable
fun meterUpdateLabelOf(unit: String?): String = LocalResources.current.meterUpdateLabel(unit)

@Composable
fun meterLeftTextOf(due: EffectiveDue, unit: String?, today: LocalDate): String? =
    LocalResources.current.meterLeftText(due, unit, today)

@Composable
fun meterStaleTextOf(last: LocalDate?, unit: String?, today: LocalDate): String =
    LocalResources.current.meterStaleText(last, unit, today)

@Composable
fun meterSummaryTextOf(meter: MeterSummary, today: LocalDate): String = LocalResources.current.meterSummaryText(meter, today)

@Composable
fun intervalUnitLabelOf(unit: IntervalUnit, count: Int): String = LocalResources.current.intervalUnitLabel(unit, count)

@Composable
fun relativeDateText(date: LocalDate, today: LocalDate): String = LocalResources.current.relativeDate(date, today)

@Composable
fun dateWithRelativeText(date: LocalDate, today: LocalDate): String =
    LocalResources.current.dateWithRelative(date, today)

@Composable
fun clpText(amount: Long): String = LocalResources.current.clp(amount)

@Composable
fun fileSizeTextOf(bytes: Long): String = LocalResources.current.fileSizeText(bytes)

/**
 * Shows typed digits with a dot every three, "42990" as "42.990", while the field keeps only
 * digits. The text field maps the cursor around the dots by itself.
 */
object ThousandsSeparatorOutput : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        separatorIndexes(length).forEach { insert(it, ".") }
    }

    /** Where the dots go in a number of [length] digits, right to left so inserts do not shift. */
    fun separatorIndexes(length: Int): List<Int> =
        generateSequence(length - 3) { it - 3 }.takeWhile { it > 0 }.toList()
}

/** Accepts digits only; anything else typed or pasted is rejected. */
object DigitsOnlyInput : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!asCharSequence().all(Char::isDigit)) revertAllChanges()
    }
}
