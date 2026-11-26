package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

sealed interface MergeTasksResult {
    data object Merged : MergeTasksResult

    /** Same task, a missing task or tasks of different items. */
    data object Invalid : MergeTasksResult
}

/**
 * Merges [source] into [target] (RF-06): moves its entries and manual reminders, deletes the
 * source task and recalculates the target's automatic reminder. The source's automatic reminder
 * is dropped, so the target keeps a single one.
 */
class MergeTasks @Inject constructor(
    private val transaction: TransactionRunner,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val reminders: ReminderRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
) {
    suspend operator fun invoke(sourceTaskId: Long, targetTaskId: Long): MergeTasksResult {
        val touched = mutableSetOf<Long>()
        val result = transaction.inTransaction {
            if (sourceTaskId == targetTaskId) return@inTransaction MergeTasksResult.Invalid
            val source = tasks.get(sourceTaskId)
            val target = tasks.get(targetTaskId)
            if (source == null || target == null || source.itemId != target.itemId) {
                return@inTransaction MergeTasksResult.Invalid
            }
            entries.moveToTask(source.id, target.id)
            reminders.getAutoForTask(source.id).forEach {
                reminders.delete(it.id)
                touched += it.id
            }
            reminders.moveManualToTask(source.id, target.id)
            tasks.delete(source.id)
            touched += recalculate.forTask(target.id)
            MergeTasksResult.Merged
        }
        if (result == MergeTasksResult.Merged) changes.onRemindersChanged(touched)
        return result
    }
}
