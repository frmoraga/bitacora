package cl.francisco.bitacora.domain.schedule

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** One due item of the home screen widget (RF-33). A private one carries no names (SPEC §12). */
data class WidgetRow(
    val reminderId: Long,
    val itemId: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val status: ReminderStatus,
    /** All three null for a reminder of a sensitive category: "Recordatorio privado". */
    val emoji: String?,
    val itemName: String?,
    val title: String?,
) {
    val isPrivate: Boolean get() = itemName == null
}

sealed interface WidgetContent {
    /** Up to three rows; none means "Nada pendiente". */
    data class Upcoming(val rows: List<WidgetRow>) : WidgetContent

    /** With the app lock on, only how many are overdue and due today (SPEC §9, §12). */
    data class Locked(val overdue: Int, val dueToday: Int) : WidgetContent
}

/** What the widget shows, from the list of Upcoming (section 9, "Widget de inicio"). */
object WidgetAssembler {
    const val MAX_ROWS = 3

    /**
     * [sorted] is Upcoming's list, by effective date with overdue ones first. The widget takes the
     * first three that have a date: "Sin fecha estimada" has nothing to count down to.
     */
    fun build(sorted: List<UpcomingReminder>, today: LocalDate, locked: Boolean): WidgetContent {
        val dated = sorted.filter { it.due.date != null }
        if (locked) {
            return WidgetContent.Locked(
                overdue = dated.count { checkNotNull(it.due.date).isBefore(today) },
                dueToday = dated.count { it.due.date == today },
            )
        }
        return WidgetContent.Upcoming(dated.take(MAX_ROWS).map(::row))
    }

    private fun row(upcoming: UpcomingReminder): WidgetRow {
        val private = upcoming.category.isSensitive
        return WidgetRow(
            reminderId = upcoming.reminder.id,
            itemId = upcoming.item.id,
            date = checkNotNull(upcoming.due.date),
            time = upcoming.reminder.dueTime,
            status = upcoming.status,
            emoji = upcoming.emoji.takeUnless { private },
            itemName = upcoming.item.name.takeUnless { private },
            title = upcoming.title.takeUnless { private },
        )
    }

    /**
     * "Hoy" and "mañana" change at midnight: the widget refreshes a minute after it, in the
     * phone's current zone (a daylight saving change only moves the next run).
     */
    fun delayUntilNextRefresh(now: Instant, zone: ZoneId): Duration {
        val local = now.atZone(zone)
        val next = local.toLocalDate().plusDays(1).atTime(MIDNIGHT_REFRESH).atZone(zone)
        return Duration.between(local, next)
    }

    val MIDNIGHT_REFRESH: LocalTime = LocalTime.of(0, 1)
}
