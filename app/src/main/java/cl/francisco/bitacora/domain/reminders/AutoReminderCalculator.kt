package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.schedule.DueDateCalculator

/** What to do with a task's automatic reminder after a change. */
sealed interface AutoReminderChange {
    data object None : AutoReminderChange

    data class Delete(val reminder: Reminder) : AutoReminderChange

    data class Create(val reminder: Reminder) : AutoReminderChange

    data class Update(val reminder: Reminder) : AutoReminderChange
}

/** Pure version of the recalculation in SPEC §5.5. The caller applies the change in a transaction. */
object AutoReminderCalculator {

    /**
     * @param entries entries of [task] (others are ignored).
     * @param itemReadings meter readings of the task's item.
     * @param existing the task's current automatic reminder, if any.
     */
    fun compute(
        task: Task,
        entries: Collection<Entry>,
        itemReadings: Collection<MeterReading>,
        existing: Reminder?,
    ): AutoReminderChange {
        // 1. Not repeating or switched off: no automatic reminder.
        if (!task.generatesReminder) return deleteIfExists(existing)

        // 2. Without entries there is nothing to count from (RF-15).
        val last = DueDateCalculator.lastEntry(entries.filter { it.taskId == task.id })
            ?: return deleteIfExists(existing)

        // 3. Dates from the last entry.
        val dueDate = DueDateCalculator.dueDate(last, task.recurrence.time)
        val dueMeter = DueDateCalculator.dueMeter(last, task.recurrence.meter, itemReadings)

        // 4. Create it if it does not exist.
        if (existing == null) {
            return AutoReminderChange.Create(
                Reminder(
                    itemId = task.itemId,
                    taskId = task.id,
                    source = ReminderSource.AUTO,
                    dueDate = dueDate,
                    dueMeter = dueMeter,
                    baseEntryId = last.id,
                    advanceDays = task.advanceDays,
                    state = ReminderState.PENDING,
                ),
            )
        }

        // 5. Update only when something changed; that also clears snooze and last notice.
        val changed = existing.dueDate != dueDate ||
            existing.dueMeter != dueMeter ||
            existing.advanceDays != task.advanceDays ||
            existing.baseEntryId != last.id
        if (!changed) return AutoReminderChange.None
        return AutoReminderChange.Update(
            existing.copy(
                dueDate = dueDate,
                dueMeter = dueMeter,
                advanceDays = task.advanceDays,
                baseEntryId = last.id,
                state = ReminderState.PENDING,
                snoozedUntil = null,
                lastNotifiedOn = null,
            ),
        )
    }

    private fun deleteIfExists(existing: Reminder?): AutoReminderChange =
        if (existing == null) AutoReminderChange.None else AutoReminderChange.Delete(existing)
}
