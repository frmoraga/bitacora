package cl.francisco.bitacora.core.notifications

import android.content.res.Resources
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.meterLeftText
import cl.francisco.bitacora.core.ui.relativeDate
import cl.francisco.bitacora.domain.reminders.NoticeType
import cl.francisco.bitacora.domain.reminders.TimedNoticeCalculator
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Notification texts of SPEC §8 ("Contenido").

/** "🚗 Auto: Cambio de aceite". */
fun Resources.noticeTitle(upcoming: UpcomingReminder): String =
    getString(R.string.notice_title, upcoming.emoji, upcoming.item.name, upcoming.title)

/**
 * Day-based notice: "Vence el 10-01-2027, en 14 días", "Vence hoy", "Vencido hace 12 días" and,
 * with a time, "Mañana a las 15:30" or "Hoy a las 15:30" (SPEC §5.11). Reminders by meter add
 * "· faltan ~600 km" or "· ~55.400 km estimados".
 */
fun Resources.dayNoticeText(upcoming: UpcomingReminder, type: NoticeType, today: LocalDate): String {
    val date = upcoming.due.date ?: return ""
    val text = dayText(upcoming, date, type, today)
    val meter = meterLeftText(upcoming.due, upcoming.item.meterUnit, today) ?: return text
    return getString(R.string.format_two_parts, text, meter)
}

private fun Resources.dayText(upcoming: UpcomingReminder, date: LocalDate, type: NoticeType, today: LocalDate): String {
    val time = upcoming.reminder.dueTime?.let(BitacoraFormats::time)
    return when (type) {
        NoticeType.ADVANCE -> when {
            time == null -> getString(R.string.notice_due_on, BitacoraFormats.shortDate(date), relativeDate(date, today))
            date == today.plusDays(1) -> getString(R.string.notice_tomorrow_at, time)
            else -> getString(R.string.notice_on_date_at, BitacoraFormats.shortDate(date), time, relativeDate(date, today))
        }
        NoticeType.DUE_TODAY -> if (time == null) getString(R.string.notice_due_today) else getString(R.string.notice_today_at, time)
        NoticeType.OVERDUE -> getString(R.string.notice_overdue, relativeDate(date, today))
    }
}

/** Exact-time notice: "En 2 horas, a las 15:30", counted from [now]. */
fun Resources.timedNoticeText(upcoming: UpcomingReminder, now: Instant, zone: ZoneId): String {
    val time = upcoming.reminder.dueTime?.let(BitacoraFormats::time).orEmpty()
    val dueAt = TimedNoticeCalculator.dueAt(upcoming.reminder, zone) ?: return time
    // Rounded up to the minute: an alarm a few seconds late still says "15 minutos".
    val minutes = (Duration.between(now, dueAt).seconds + 59) / 60
    return when {
        minutes <= 1 -> getString(R.string.notice_now_at, time)
        minutes < 60 -> getQuantityString(R.plurals.notice_in_minutes, minutes.toInt(), minutes.toInt(), time)
        else -> {
            val hours = ((minutes + 30) / 60).toInt()
            getQuantityString(R.plurals.notice_in_hours, hours, hours, time)
        }
    }
}
