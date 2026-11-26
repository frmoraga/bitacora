package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

sealed interface CompleteReminderResult {
    data object Completed : CompleteReminderResult

    /** Automatic reminders are fulfilled by recording an entry, never marked as done. */
    data object NotAllowed : CompleteReminderResult

    data object NotFound : CompleteReminderResult
}

/** Marks a pending manual reminder as done (SPEC §5.6). */
class CompleteReminder @Inject constructor(
    private val transaction: TransactionRunner,
    private val reminders: ReminderRepository,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(reminderId: Long, entryId: Long? = null): CompleteReminderResult {
        val result = transaction.inTransaction {
            val reminder = reminders.get(reminderId) ?: return@inTransaction CompleteReminderResult.NotFound
            if (reminder.source != ReminderSource.MANUAL || !reminder.isPending) {
                return@inTransaction CompleteReminderResult.NotAllowed
            }
            reminders.update(
                reminder.copy(
                    state = ReminderState.DONE,
                    completedAt = time.now(),
                    completedByEntryId = entryId,
                ),
            )
            CompleteReminderResult.Completed
        }
        if (result == CompleteReminderResult.Completed) changes.onRemindersChanged(setOf(reminderId))
        return result
    }
}
