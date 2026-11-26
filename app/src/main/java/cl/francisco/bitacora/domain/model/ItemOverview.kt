package cl.francisco.bitacora.domain.model

import cl.francisco.bitacora.domain.schedule.MeterSummary
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import java.time.LocalDate

/** Latest entry of an item, for "Cambio de filtro · hace 4 meses" in the item list (RF-04). */
data class LastActivity(
    val itemId: Long,
    val entryId: Long,
    val taskName: String,
    val date: LocalDate,
)

/** One row of the item list. */
data class ItemSummary(
    val item: Item,
    val category: Category,
    val lastActivity: LastActivity?,
) {
    val emoji: String get() = item.emoji ?: category.emoji
}

/** Items of one category, in the order the list shows them. */
data class ItemSection(val category: Category, val items: List<ItemSummary>)

/** A task of an item with what its rows need. */
data class TaskSummary(
    val task: Task,
    val entryCount: Int,
    val lastEntry: Entry?,
    /** Its pending automatic reminder, if the task repeats, has entries and reminds. */
    val autoReminder: UpcomingReminder? = null,
)

/** Everything the item detail shows (section 9, "Detalle de elemento"). */
data class ItemDetail(
    val item: Item,
    val category: Category,
    /** Most recently done first. */
    val tasks: List<TaskSummary>,
    /** Newest first. */
    val entries: List<Entry>,
    /** Pending manual reminders, by effective date. */
    val manualReminders: List<UpcomingReminder> = emptyList(),
    /** Null when the item has no meter. */
    val meter: MeterSummary? = null,
    /** Null when no entry has a cost (RF-23). */
    val spending: ItemSpending? = null,
) {
    val emoji: String get() = item.emoji ?: category.emoji

    /** Repeating tasks by next due date; those without one go last. */
    val repeatingTasks: List<TaskSummary>
        get() = tasks.filter { it.task.repeats }
            .sortedWith(compareBy(nullsLast()) { it.autoReminder?.due?.date })

    val otherTasks: List<TaskSummary> get() = tasks.filterNot { it.task.repeats }

    fun taskName(taskId: Long): String = tasks.firstOrNull { it.task.id == taskId }?.task?.name.orEmpty()

    /** Name of the task whose entry recorded [reading]; null for a reading taken with "Actualizar km". */
    fun readingTaskName(reading: MeterReading): String? {
        val entryId = reading.entryId ?: return null
        return entries.firstOrNull { it.id == entryId }?.let { taskName(it.taskId) }
    }
}

/** What deleting an item takes with it, for the confirmation (RF-03). */
data class ItemDeletionSummary(val entries: Int, val attachments: Int)
