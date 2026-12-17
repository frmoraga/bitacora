package cl.francisco.bitacora.feature.tasks

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.meterText
import cl.francisco.bitacora.domain.reminders.NoticePreview
import cl.francisco.bitacora.domain.reminders.NoticePreview.Timing

/**
 * The sentence of the task form that says when it will notify (SPEC §9, "Actividad"): "Toca el
 * 19-03-2027. Te avisaré el 12-03-2027 (7 días antes) y ese mismo día, a las 09:00. Si se te pasa,
 * te volveré a avisar cada 7 días hasta que lo anotes."
 */
fun Resources.noticePreviewText(preview: NoticePreview, meterUnit: String?): String = when (preview) {
    NoticePreview.NoRepetition -> getString(R.string.task_form_no_repetition)
    NoticePreview.RemindersOff -> getString(R.string.notice_preview_off)
    is NoticePreview.Scheduled -> listOfNotNull(
        whenText(preview, meterUnit),
        meterFirstText(preview, meterUnit),
        missedText(preview),
    ).joinToString(" ")
}

@Composable
fun noticePreviewText(preview: NoticePreview, meterUnit: String?): String =
    LocalResources.current.noticePreviewText(preview, meterUnit)

private fun Resources.whenText(preview: NoticePreview.Scheduled, meterUnit: String?): String {
    val time = BitacoraFormats.time(preview.notifyTime)
    val due = preview.due
    val advanceOn = preview.advanceOn
    return when {
        due == null -> {
            val meter = meterText(preview.meterInterval ?: 0, meterUnit)
            if (preview.advanceDays > 0) {
                getString(R.string.notice_preview_meter, advanceText(preview.advanceDays), meter)
            } else {
                getString(R.string.notice_preview_meter_same_day, meter)
            }
        }
        preview.timing == Timing.OVERDUE -> getString(R.string.notice_preview_overdue, BitacoraFormats.shortDate(due))
        preview.timing == Timing.TODAY -> getString(R.string.notice_preview_today)
        // AHEAD with an advance notice still to come.
        preview.timing == Timing.AHEAD && advanceOn != null -> getString(
            if (preview.fromToday) R.string.notice_preview_ahead_from_today else R.string.notice_preview_ahead,
            BitacoraFormats.shortDate(due),
            BitacoraFormats.shortDate(advanceOn),
            advanceText(preview.advanceDays),
            time,
        )
        // No advance notice, or its window is already open: the day itself is what is left.
        else -> getString(
            if (preview.fromToday) R.string.notice_preview_on_the_day_from_today else R.string.notice_preview_on_the_day,
            BitacoraFormats.shortDate(due),
            time,
        )
    }
}

/** By time and by meter: the meter may come first. */
private fun Resources.meterFirstText(preview: NoticePreview.Scheduled, meterUnit: String?): String? {
    val meter = preview.meterInterval ?: return null
    if (preview.due == null || preview.timing == Timing.OVERDUE) return null
    return getString(R.string.notice_preview_meter_first, meterText(meter, meterUnit))
}

/** What happens after the date passes without an entry. */
private fun Resources.missedText(preview: NoticePreview.Scheduled): String {
    val days = preview.overdueRepeatDays
    val overdue = preview.timing == Timing.OVERDUE
    return when {
        overdue && days > 0 -> getQuantityString(R.plurals.notice_preview_overdue_repeat, days, days)
        overdue -> getString(R.string.notice_preview_overdue_no_repeat)
        days > 0 -> getQuantityString(R.plurals.notice_preview_repeat, days, days)
        else -> getString(R.string.notice_preview_no_repeat)
    }
}

private fun Resources.advanceText(days: Int): String = getQuantityString(R.plurals.advance_days_before, days, days)
