package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.reminders.AutoReminderCalculator
import cl.francisco.bitacora.domain.reminders.AutoReminderChange
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import javax.inject.Inject

/**
 * Applies SPEC §5.5 to the database. Callers must already be inside a transaction.
 * Every function returns the ids of the reminders it created, updated or deleted, so callers
 * can refresh notifications and alarms.
 */
class RecalculateAutoReminders @Inject constructor(
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val readings: MeterReadingRepository,
    private val reminders: ReminderRepository,
) {
    suspend fun forTask(taskId: Long): Set<Long> {
        val touched = mutableSetOf<Long>()
        val autos = reminders.getAutoForTask(taskId).sortedBy { it.id }
        val task = tasks.get(taskId)
        if (task == null) {
            autos.forEach { reminders.delete(it.id); touched += it.id }
            return touched
        }
        // A task has at most one automatic reminder: repair any duplicate.
        val existing = autos.firstOrNull()
        autos.drop(1).forEach { reminders.delete(it.id); touched += it.id }

        val change = AutoReminderCalculator.compute(
            task = task,
            entries = entries.getByTask(taskId),
            itemReadings = readings.getByItem(task.itemId),
            existing = existing,
        )
        when (change) {
            AutoReminderChange.None -> Unit
            is AutoReminderChange.Delete -> {
                reminders.delete(change.reminder.id)
                touched += change.reminder.id
            }
            is AutoReminderChange.Create -> touched += reminders.insert(change.reminder)
            is AutoReminderChange.Update -> {
                reminders.update(change.reminder)
                touched += change.reminder.id
            }
        }
        return touched
    }

    /**
     * All tasks of an item; used when one of its meter readings changes. Reminders by meter count
     * as touched even when their due value stays: the reading moves their projected date and the
     * km left that a visible notice shows.
     */
    suspend fun forItem(itemId: Long): Set<Long> {
        val touched = tasks.getByItem(itemId).flatMapTo(mutableSetOf()) { forTask(it.id) }
        reminders.getPendingByItem(itemId)
            .filter { it.source == ReminderSource.AUTO && it.dueMeter != null }
            .mapTo(touched) { it.id }
        return touched
    }

    /** Every task; used after importing a backup. */
    suspend fun forAll(): Set<Long> =
        tasks.getAll().flatMapTo(mutableSetOf()) { forTask(it.id) }
}
