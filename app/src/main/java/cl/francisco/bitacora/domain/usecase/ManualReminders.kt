package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** What the manual reminder form submits (RF-12). */
data class ManualReminderDraft(
    /** Null for a new reminder. */
    val reminderId: Long? = null,
    val itemId: Long,
    val taskId: Long? = null,
    val title: String,
    val dueDate: LocalDate?,
    val dueTime: LocalTime? = null,
    val advanceDays: Int,
    /** Only used with [dueTime]; null means the default of 60 minutes. */
    val advanceMinutes: Int? = null,
    val note: String? = null,
)

enum class ReminderError {
    TITLE_REQUIRED,
    DATE_REQUIRED,
    INVALID_ADVANCE_DAYS,
    INVALID_ADVANCE_MINUTES,
    ITEM_NOT_FOUND,
    TASK_NOT_FOUND,
    REMINDER_NOT_FOUND,
}

sealed interface SaveReminderResult {
    data class Saved(val reminderId: Long, val created: Boolean) : SaveReminderResult

    data class Invalid(val errors: Set<ReminderError>) : SaveReminderResult
}

/**
 * Creates or edits a manual reminder. A manual reminder is never recalculated (SPEC §3).
 *
 * Moving its date or time clears the snooze and the notices already sent, so the new date gets
 * its own notices; changing the date, time or minutes in advance also clears the timed notice
 * (SPEC §5.11). The change listener then reschedules its exact alarm.
 */
class SaveManualReminder @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val tasks: TaskRepository,
    private val reminders: ReminderRepository,
    private val changes: ReminderChangeListener,
) {
    suspend operator fun invoke(draft: ManualReminderDraft): SaveReminderResult {
        val fieldErrors = validate(draft)
        if (fieldErrors.isNotEmpty()) return SaveReminderResult.Invalid(fieldErrors)
        val dueDate = checkNotNull(draft.dueDate)

        val result = transaction.inTransaction {
            items.get(draft.itemId) ?: return@inTransaction invalid(ReminderError.ITEM_NOT_FOUND)
            if (draft.taskId != null && tasks.get(draft.taskId)?.itemId != draft.itemId) {
                return@inTransaction invalid(ReminderError.TASK_NOT_FOUND)
            }
            val previous = draft.reminderId?.let { id ->
                reminders.get(id)?.takeIf { it.source == ReminderSource.MANUAL && it.itemId == draft.itemId }
                    ?: return@inTransaction invalid(ReminderError.REMINDER_NOT_FOUND)
            }
            val advanceMinutes = draft.dueTime?.let { draft.advanceMinutes ?: Reminder.DEFAULT_ADVANCE_MINUTES }
            val base = previous ?: Reminder(
                itemId = draft.itemId,
                source = ReminderSource.MANUAL,
                advanceDays = draft.advanceDays,
                state = ReminderState.PENDING,
                createdAt = Instant.EPOCH,
            )
            val moved = previous != null && (previous.dueDate != dueDate || previous.dueTime != draft.dueTime)
            val timedChanged = previous != null && (moved || previous.advanceMinutes != advanceMinutes)
            val reminder = base.copy(
                taskId = draft.taskId,
                title = draft.title.trim(),
                note = draft.note.cleaned(),
                dueDate = dueDate,
                dueTime = draft.dueTime,
                advanceDays = draft.advanceDays,
                advanceMinutes = advanceMinutes,
                snoozedUntil = if (moved) null else base.snoozedUntil,
                lastNotifiedOn = if (moved) null else base.lastNotifiedOn,
                timedNotifiedAt = if (timedChanged) null else base.timedNotifiedAt,
            )
            if (previous == null) {
                SaveReminderResult.Saved(reminders.insert(reminder), created = true)
            } else {
                reminders.update(reminder)
                SaveReminderResult.Saved(previous.id, created = false)
            }
        }
        // Reschedules its exact alarm and drops a stale visible notice.
        if (result is SaveReminderResult.Saved) changes.onRemindersChanged(setOf(result.reminderId))
        return result
    }

    private fun invalid(error: ReminderError) = SaveReminderResult.Invalid(setOf(error))

    internal companion object {
        fun validate(draft: ManualReminderDraft): Set<ReminderError> = buildSet {
            if (draft.title.isBlank()) add(ReminderError.TITLE_REQUIRED)
            if (draft.dueDate == null) add(ReminderError.DATE_REQUIRED)
            if (draft.advanceDays !in Task.ADVANCE_DAYS_RANGE) add(ReminderError.INVALID_ADVANCE_DAYS)
            val minutes = draft.advanceMinutes
            if (draft.dueTime != null && minutes != null && minutes !in Reminder.ADVANCE_MINUTES_OPTIONS) {
                add(ReminderError.INVALID_ADVANCE_MINUTES)
            }
        }
    }
}

/** Deletes a manual reminder (RF-14). Automatic ones are switched off instead ([SetTaskReminders]). */
class DeleteReminder @Inject constructor(
    private val reminders: ReminderRepository,
    private val changes: ReminderChangeListener,
) {
    /** Returns false if it does not exist or is automatic. */
    suspend operator fun invoke(reminderId: Long): Boolean {
        val reminder = reminders.get(reminderId) ?: return false
        if (reminder.source != ReminderSource.MANUAL) return false
        reminders.delete(reminderId)
        changes.onRemindersChanged(setOf(reminderId))
        return true
    }
}

/** The task's "Recordarme" switch; "Dejar de recordar" turns it off (RF-14). */
class SetTaskReminders @Inject constructor(
    private val transaction: TransactionRunner,
    private val tasks: TaskRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
) {
    /** Returns false if the task does not exist. */
    suspend operator fun invoke(taskId: Long, enabled: Boolean): Boolean {
        val touched = transaction.inTransaction {
            val task = tasks.get(taskId) ?: return@inTransaction null
            if (task.remindersEnabled != enabled) tasks.update(task.copy(remindersEnabled = enabled))
            recalculate.forTask(taskId)
        } ?: return false
        changes.onRemindersChanged(touched)
        return true
    }
}
