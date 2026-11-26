package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

sealed interface DeleteTaskResult {
    data object Deleted : DeleteTaskResult

    /** Tasks with entries are merged instead (RF-06, [MergeTasks]). */
    data class HasEntries(val count: Int) : DeleteTaskResult

    data object NotFound : DeleteTaskResult
}

/** Deletes a task without entries; its reminders go with it by cascade (RF-06). */
class DeleteTask @Inject constructor(
    private val transaction: TransactionRunner,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val reminders: ReminderRepository,
    private val changes: ReminderChangeListener,
) {
    suspend operator fun invoke(taskId: Long): DeleteTaskResult {
        var removed: Set<Long> = emptySet()
        val result = transaction.inTransaction {
            tasks.get(taskId) ?: return@inTransaction DeleteTaskResult.NotFound
            val count = entries.countByTask(taskId)
            if (count > 0) return@inTransaction DeleteTaskResult.HasEntries(count)
            removed = reminders.getByTask(taskId).map { it.id }.toSet()
            tasks.delete(taskId)
            DeleteTaskResult.Deleted
        }
        if (result == DeleteTaskResult.Deleted) changes.onRemindersChanged(removed)
        return result
    }
}
