package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** What the entry form submits (RF-07). Only the task and the date are required. */
data class EntryDraft(
    /** Null for a new entry. */
    val entryId: Long? = null,
    val itemId: Long,
    /** An existing task of the item. When null, [taskName] is looked up or created. */
    val taskId: Long? = null,
    val taskName: String = "",
    val date: LocalDate,
    val description: String? = null,
    val outcome: String? = null,
    val place: String? = null,
    val costClp: Long? = null,
    val meterValue: Long? = null,
    /** Pending manual reminders of the task to mark as done with this entry (SPEC §5.6). */
    val completeReminderIds: Set<Long> = emptySet(),
    /** "Repetir cada…" (RF-09): becomes the task's repetition. */
    val newRecurrence: Recurrence? = null,
    /** "Recordar una vez el…" (RF-09): a manual reminder for this task. */
    val oneTimeReminder: OneTimeReminderDraft? = null,
    /** Photos and PDFs picked in the form, already processed into the pending folder (SPEC §10). */
    val newAttachments: List<PendingAttachment> = emptyList(),
    /** Attachments of the entry being edited that the user removed (RF-20). */
    val removeAttachmentIds: Set<Long> = emptySet(),
)

/** A one-off reminder created from the entry form; its title is the task name. */
data class OneTimeReminderDraft(
    val date: LocalDate,
    val time: LocalTime? = null,
    /** Null: 1 day with a time (the day before, SPEC §5.11), otherwise the default from Settings. */
    val advanceDays: Int? = null,
    /** Null: 60 minutes. Only used with [time]. */
    val advanceMinutes: Int? = null,
)

enum class EntryError {
    ENTRY_NOT_FOUND,
    ITEM_NOT_FOUND,
    TASK_NOT_FOUND,
    TASK_REQUIRED,
    FUTURE_DATE,
    COST_OUT_OF_RANGE,
    NEGATIVE_METER,
    ITEM_HAS_NO_METER,
    INVALID_RECURRENCE,
    INVALID_ONE_TIME_REMINDER,

    /** More than 10 attachments (RF-19). */
    TOO_MANY_ATTACHMENTS,
}

sealed interface SaveEntryResult {
    data class Saved(val entryId: Long, val taskId: Long, val createdTask: Boolean) : SaveEntryResult

    data class Invalid(val errors: Set<EntryError>) : SaveEntryResult
}

/**
 * Creates or edits an entry with its meter reading and attachments, creating the task if the name
 * is new, and recalculates the affected automatic reminders, all in one transaction. New attachment
 * files move in before it and go back if it fails; removed ones are deleted after the commit.
 */
class SaveEntry @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val readings: MeterReadingRepository,
    private val reminders: ReminderRepository,
    private val attachments: AttachmentRepository,
    private val recalculate: RecalculateAutoReminders,
    private val settings: SettingsRepository,
    private val attachmentFiles: AttachmentFiles,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    /** What the transaction leaves for after the commit. */
    private class AfterCommit {
        val touched = mutableSetOf<Long>()
        val removedFiles = mutableListOf<String>()
    }

    suspend operator fun invoke(draft: EntryDraft): SaveEntryResult {
        val errors = validate(draft, time.today())
        if (errors.isNotEmpty()) return SaveEntryResult.Invalid(errors)
        val defaultAdvanceDays = settings.current().defaultAdvanceDays
        val after = AfterCommit()
        val newFiles = draft.newAttachments.map { it.fileName }
        // Files first; if the transaction does not save them they go back (SPEC §10).
        attachmentFiles.commit(newFiles)
        val result = try {
            transaction.inTransaction { save(draft, defaultAdvanceDays, after) }
        } catch (error: Throwable) {
            withContext(NonCancellable) { attachmentFiles.rollback(newFiles) }
            throw error
        }
        if (result is SaveEntryResult.Saved) {
            attachmentFiles.delete(after.removedFiles)
            // Recording or completing cancels the visible notice of those reminders (SPEC §8).
            changes.onRemindersChanged(after.touched)
        } else {
            attachmentFiles.rollback(newFiles)
        }
        return result
    }

    private suspend fun save(draft: EntryDraft, defaultAdvanceDays: Int, after: AfterCommit): SaveEntryResult {
        val touched = after.touched
        val previous = draft.entryId?.let { entries.get(it) ?: return invalid(EntryError.ENTRY_NOT_FOUND) }
        // An entry never changes item.
        val item = items.get(previous?.itemId ?: draft.itemId) ?: return invalid(EntryError.ITEM_NOT_FOUND)
        // Every check that reads the database goes before the first write.
        val needsMeter = draft.meterValue != null || draft.newRecurrence?.meter != null
        if (needsMeter && !item.hasMeter) return invalid(EntryError.ITEM_HAS_NO_METER)
        val existing = previous?.let { attachments.getByEntry(it.id) }.orEmpty()
        val removed = existing.filter { it.id in draft.removeAttachmentIds }
        if (existing.size - removed.size + draft.newAttachments.size > Attachment.MAX_PER_ENTRY) {
            return invalid(EntryError.TOO_MANY_ATTACHMENTS)
        }

        var createdTask = false
        val task = if (draft.taskId != null) {
            tasks.get(draft.taskId)?.takeIf { it.itemId == item.id } ?: return invalid(EntryError.TASK_NOT_FOUND)
        } else {
            tasks.findByName(item.id, draft.taskName) ?: run {
                // A new name creates a task that does not repeat (SPEC §3).
                createdTask = true
                val newTask = Task(itemId = item.id, name = draft.taskName.trim(), advanceDays = defaultAdvanceDays)
                newTask.copy(id = tasks.insert(newTask))
            }
        }

        val entry = Entry(
            id = previous?.id ?: 0,
            itemId = item.id,
            taskId = task.id,
            date = draft.date,
            description = draft.description.cleaned(),
            outcome = draft.outcome.cleaned(),
            place = draft.place.cleaned(),
            costClp = draft.costClp,
            createdAt = previous?.createdAt ?: Instant.EPOCH,
        )
        val entryId = if (previous == null) {
            entries.insert(entry)
        } else {
            entries.update(entry)
            previous.id
        }

        removed.forEach { attachment ->
            attachments.delete(attachment.id)
            after.removedFiles += attachment.fileName
        }
        draft.newAttachments.forEach { pending ->
            attachments.insert(
                Attachment(
                    entryId = entryId,
                    fileName = pending.fileName,
                    displayName = pending.displayName,
                    mimeType = pending.mimeType,
                    sizeBytes = pending.sizeBytes,
                ),
            )
        }

        val meterChanged = syncReading(item.id, entryId, draft.date, draft.meterValue)
        touched += completeManualReminders(draft.completeReminderIds, task.id, entryId)

        draft.newRecurrence?.let { recurrence -> tasks.update(task.copy(recurrence = recurrence)) }
        // Created after the completions, so it is never completed by this same entry.
        draft.oneTimeReminder?.let { once ->
            touched += reminders.insert(
                Reminder(
                    itemId = item.id,
                    taskId = task.id,
                    source = ReminderSource.MANUAL,
                    title = task.name,
                    dueDate = once.date,
                    dueTime = once.time,
                    advanceDays = once.advanceDays ?: if (once.time != null) 1 else defaultAdvanceDays,
                    advanceMinutes = once.time?.let { once.advanceMinutes ?: Reminder.DEFAULT_ADVANCE_MINUTES },
                    state = ReminderState.PENDING,
                ),
            )
        }

        if (meterChanged) {
            // A reading can move the due meter of any task of the item.
            touched += recalculate.forItem(item.id)
        } else {
            touched += recalculate.forTask(task.id)
            if (previous != null && previous.taskId != task.id) touched += recalculate.forTask(previous.taskId)
        }
        return SaveEntryResult.Saved(entryId = entryId, taskId = task.id, createdTask = createdTask)
    }

    /** Keeps the entry's meter reading in step with the form. Returns true if it changed. */
    private suspend fun syncReading(itemId: Long, entryId: Long, date: LocalDate, value: Long?): Boolean {
        val current = readings.getByEntry(entryId)
        if (value == null) {
            if (current == null) return false
            readings.delete(current.id)
            return true
        }
        if (current == null) {
            readings.insert(MeterReading(itemId = itemId, entryId = entryId, date = date, value = value))
            return true
        }
        if (current.value == value && current.date == date) return false
        readings.update(current.copy(value = value, date = date))
        return true
    }

    /** Returns the ids it marked as done. */
    private suspend fun completeManualReminders(ids: Set<Long>, taskId: Long, entryId: Long): Set<Long> {
        if (ids.isEmpty()) return emptySet()
        val now = time.now()
        val done = mutableSetOf<Long>()
        for (id in ids) {
            val reminder = reminders.get(id) ?: continue
            if (reminder.source != ReminderSource.MANUAL || !reminder.isPending || reminder.taskId != taskId) continue
            reminders.update(
                reminder.copy(state = ReminderState.DONE, completedAt = now, completedByEntryId = entryId),
            )
            done += id
        }
        return done
    }

    private fun invalid(error: EntryError) = SaveEntryResult.Invalid(setOf(error))

    internal companion object {
        fun validate(draft: EntryDraft, today: LocalDate): Set<EntryError> = buildSet {
            if (draft.taskId == null && draft.taskName.isBlank()) add(EntryError.TASK_REQUIRED)
            if (draft.date.isAfter(today)) add(EntryError.FUTURE_DATE)
            if (draft.costClp != null && draft.costClp !in Entry.COST_RANGE) add(EntryError.COST_OUT_OF_RANGE)
            if (draft.meterValue != null && draft.meterValue < 0) add(EntryError.NEGATIVE_METER)
            if (draft.newAttachments.size > Attachment.MAX_PER_ENTRY) add(EntryError.TOO_MANY_ATTACHMENTS)
            draft.newRecurrence?.let { recurrence ->
                val time = recurrence.time
                val invalidTime = time != null && time.value !in TimeInterval.VALID_RANGE
                val invalidMeter = recurrence.meter != null && recurrence.meter <= 0
                if (!recurrence.repeats || invalidTime || invalidMeter) add(EntryError.INVALID_RECURRENCE)
            }
            draft.oneTimeReminder?.let { once ->
                val days = once.advanceDays
                val minutes = once.advanceMinutes
                val invalidDays = days != null && days !in Task.ADVANCE_DAYS_RANGE
                val invalidMinutes = minutes != null && minutes !in Reminder.ADVANCE_MINUTES_OPTIONS
                if (invalidDays || invalidMinutes) add(EntryError.INVALID_ONE_TIME_REMINDER)
            }
        }
    }
}

/** Blank optional text is stored as null. */
internal fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
