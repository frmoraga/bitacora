package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.text.TextNormalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A pending reminder with everything the Upcoming screen and the daily check need. */
data class UpcomingReminder(
    val reminder: Reminder,
    val item: Item,
    val category: Category,
    val task: Task?,
    val due: EffectiveDue,
    val status: ReminderStatus,
) {
    val emoji: String get() = item.emoji ?: category.emoji

    /** Manual reminders have a title; automatic ones show the task name. */
    val title: String get() = reminder.title ?: task?.name.orEmpty()

    /** An automatic reminder of a task that repeats by meter. */
    val repeatsByMeter: Boolean
        get() = reminder.source == ReminderSource.AUTO && item.hasMeter && task?.recurrence?.meter != null

    /** RF-18: repeats by meter and the item has no reading in the last 30 days. */
    fun needsMeterUpdate(today: LocalDate): Boolean = repeatsByMeter && MeterSummary.isStale(due.lastReading, today)
}

/** Sections of the Upcoming screen (RF-13), in display order. */
enum class UpcomingGroup { OVERDUE, TODAY, NEXT_7_DAYS, NEXT_30_DAYS, LATER, NO_ESTIMATE }

data class UpcomingSection(val group: UpcomingGroup, val reminders: List<UpcomingReminder>)

object UpcomingAssembler {

    private val ORDER: Comparator<UpcomingReminder> =
        compareBy<UpcomingReminder, LocalDate?>(nullsLast()) { it.due.date }
            .thenBy(nullsFirst()) { it.reminder.dueTime }
            .thenBy { TextNormalizer.normalize(it.item.name) }
            .thenBy { TextNormalizer.normalize(it.title) }
            .thenBy { it.reminder.id }

    /**
     * Joins pending reminders with their item, category, task and readings, and sorts them by
     * effective date. Reminders of archived items and done reminders are left out.
     */
    fun assemble(
        today: LocalDate,
        reminders: Collection<Reminder>,
        items: Collection<Item>,
        categories: Collection<Category>,
        tasks: Collection<Task>,
        readings: Collection<MeterReading>,
    ): List<UpcomingReminder> {
        val itemsById = items.associateBy { it.id }
        val categoriesById = categories.associateBy { it.id }
        val tasksById = tasks.associateBy { it.id }
        val readingsByItem = readings.groupBy { it.itemId }
        return reminders
            .asSequence()
            .filter { it.isPending }
            .mapNotNull { reminder ->
                val item = itemsById[reminder.itemId]?.takeUnless { it.archived } ?: return@mapNotNull null
                val category = categoriesById[item.categoryId] ?: return@mapNotNull null
                build(today, reminder, item, category, reminder.taskId?.let(tasksById::get), readingsByItem[item.id].orEmpty())
            }
            .sortedWith(ORDER)
            .toList()
    }

    /** One reminder with its effective date and status, archived item or not. */
    fun build(
        today: LocalDate,
        reminder: Reminder,
        item: Item,
        category: Category,
        task: Task?,
        itemReadings: Collection<MeterReading>,
    ): UpcomingReminder {
        val due = EffectiveDateCalculator.calculate(reminder, itemReadings)
        return UpcomingReminder(
            reminder = reminder,
            item = item,
            category = category,
            task = task,
            due = due,
            status = ReminderStatus.of(due.date, today, reminder.advanceDays),
        )
    }

    fun sorted(reminders: Collection<UpcomingReminder>): List<UpcomingReminder> = reminders.sortedWith(ORDER)

    fun groupOf(today: LocalDate, effectiveDate: LocalDate?): UpcomingGroup {
        if (effectiveDate == null) return UpcomingGroup.NO_ESTIMATE
        val daysLeft = ChronoUnit.DAYS.between(today, effectiveDate)
        return when {
            daysLeft < 0 -> UpcomingGroup.OVERDUE
            daysLeft == 0L -> UpcomingGroup.TODAY
            daysLeft <= 7 -> UpcomingGroup.NEXT_7_DAYS
            daysLeft <= 30 -> UpcomingGroup.NEXT_30_DAYS
            else -> UpcomingGroup.LATER
        }
    }

    /** Non-empty sections in display order; each keeps the order of [sorted]. */
    fun group(today: LocalDate, sorted: List<UpcomingReminder>): List<UpcomingSection> {
        val byGroup = sorted.groupBy { groupOf(today, it.due.date) }
        return UpcomingGroup.entries.mapNotNull { group ->
            byGroup[group]?.let { UpcomingSection(group, it) }
        }
    }
}
