package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.Instant
import javax.inject.Inject

/** What the task form submits (RF-05). */
data class TaskDraft(
    /** Null for a new task. */
    val taskId: Long? = null,
    val itemId: Long,
    val name: String,
    val recurrence: Recurrence = Recurrence.NONE,
    /** Null on a new task means "the default from Settings"; on an edit, keep the current one. */
    val advanceDays: Int? = null,
    val remindersEnabled: Boolean = true,
    /** "Si se me pasa". Null keeps the current value (true on a new task). */
    val repeatOverdue: Boolean? = null,
)

enum class TaskError {
    ITEM_NOT_FOUND,
    TASK_NOT_FOUND,
    NAME_REQUIRED,
    DUPLICATE_NAME,
    INVALID_TIME_INTERVAL,
    INVALID_METER_INTERVAL,
    ITEM_HAS_NO_METER,
    INVALID_ADVANCE_DAYS,
}

sealed interface SaveTaskResult {
    data class Saved(val taskId: Long) : SaveTaskResult

    data class Invalid(val errors: Set<TaskError>) : SaveTaskResult
}

/** Creates or edits a task and recalculates its automatic reminder (SPEC §5.5). */
class SaveTask @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val tasks: TaskRepository,
    private val recalculate: RecalculateAutoReminders,
    private val settings: SettingsRepository,
    private val changes: ReminderChangeListener,
) {
    suspend operator fun invoke(draft: TaskDraft): SaveTaskResult {
        val fieldErrors = validate(draft)
        if (fieldErrors.isNotEmpty()) return SaveTaskResult.Invalid(fieldErrors)
        val defaultAdvanceDays = settings.current().defaultAdvanceDays

        var touched: Set<Long> = emptySet()
        val result = transaction.inTransaction {
            val item = items.get(draft.itemId) ?: return@inTransaction invalid(TaskError.ITEM_NOT_FOUND)
            val previous = draft.taskId?.let { id ->
                tasks.get(id)?.takeIf { it.itemId == item.id } ?: return@inTransaction invalid(TaskError.TASK_NOT_FOUND)
            }
            val sameName = tasks.findByName(item.id, draft.name)
            val errors = buildSet {
                if (sameName != null && sameName.id != previous?.id) add(TaskError.DUPLICATE_NAME)
                if (draft.recurrence.meter != null && !item.hasMeter) add(TaskError.ITEM_HAS_NO_METER)
            }
            if (errors.isNotEmpty()) return@inTransaction SaveTaskResult.Invalid(errors)

            val task = Task(
                id = previous?.id ?: 0,
                itemId = item.id,
                name = draft.name.trim(),
                recurrence = draft.recurrence,
                advanceDays = draft.advanceDays ?: previous?.advanceDays ?: defaultAdvanceDays,
                remindersEnabled = draft.remindersEnabled,
                repeatOverdue = draft.repeatOverdue ?: previous?.repeatOverdue ?: true,
                createdAt = previous?.createdAt ?: Instant.EPOCH,
            )
            val taskId = if (previous == null) {
                tasks.insert(task)
            } else {
                tasks.update(task)
                previous.id
            }
            touched = recalculate.forTask(taskId)
            SaveTaskResult.Saved(taskId)
        }
        if (result is SaveTaskResult.Saved) changes.onRemindersChanged(touched)
        return result
    }

    private fun invalid(error: TaskError) = SaveTaskResult.Invalid(setOf(error))

    internal companion object {
        /** Field rules of SPEC §5.9 that need no database. */
        fun validate(draft: TaskDraft): Set<TaskError> = buildSet {
            if (draft.name.isBlank()) add(TaskError.NAME_REQUIRED)
            val time = draft.recurrence.time
            if (time != null && time.value !in TimeInterval.VALID_RANGE) add(TaskError.INVALID_TIME_INTERVAL)
            val meter = draft.recurrence.meter
            if (meter != null && meter <= 0) add(TaskError.INVALID_METER_INTERVAL)
            val advance = draft.advanceDays
            if (advance != null && advance !in Task.ADVANCE_DAYS_RANGE) add(TaskError.INVALID_ADVANCE_DAYS)
        }
    }
}
