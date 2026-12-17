package cl.francisco.bitacora.feature.tasks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticePreview
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.schedule.DueDateCalculator
import cl.francisco.bitacora.domain.usecase.DeleteTask
import cl.francisco.bitacora.domain.usecase.DeleteTaskResult
import cl.francisco.bitacora.domain.usecase.MergeTasks
import cl.francisco.bitacora.domain.usecase.MergeTasksResult
import cl.francisco.bitacora.domain.usecase.SaveTask
import cl.francisco.bitacora.domain.usecase.SaveTaskResult
import cl.francisco.bitacora.domain.usecase.TaskDraft
import cl.francisco.bitacora.domain.usecase.TaskError
import cl.francisco.bitacora.navigation.TaskFormDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** What happens when the user deletes a task (RF-06). */
sealed interface TaskDeleteDialog {
    data object ConfirmDelete : TaskDeleteDialog

    /** The task has entries: it can only be merged into another task of the item. */
    data class Merge(val entryCount: Int, val targets: List<Task>) : TaskDeleteDialog

    /** It has entries and there is no other task to merge into. */
    data class CannotDelete(val entryCount: Int) : TaskDeleteDialog
}

/** What the user typed (RF-05), kept in SavedStateHandle. Numbers stay as typed text. */
@Serializable
data class TaskFormFields(
    val name: String = "",
    val byTime: Boolean = false,
    val intervalValue: String = "",
    val intervalUnit: IntervalUnit = IntervalUnit.MONTHS,
    val byMeter: Boolean = false,
    val meterInterval: String = "",
    val advanceDays: Int = 7,
    val remindersEnabled: Boolean = true,
    /** "Si se me pasa, volver a avisar" (SPEC §5.8). */
    val repeatOverdue: Boolean = true,
) {
    val repeats: Boolean get() = byTime || byMeter

    /** The typed repetition is complete and in range: the notice preview can be computed. */
    val hasValidRepetition: Boolean
        get() {
            val recurrence = recurrence()
            return recurrence.repeats &&
                recurrence.time?.let { it.value in TimeInterval.VALID_RANGE } != false &&
                recurrence.meter?.let { it > 0 } != false
        }

    fun recurrence(): Recurrence = Recurrence(
        time = if (byTime) TimeInterval(intervalValue.toIntOrNull() ?: 0, intervalUnit) else null,
        meter = if (byMeter) meterInterval.toLongOrNull() ?: 0 else null,
    )

    companion object {
        fun from(task: Task) = TaskFormFields(
            name = task.name,
            byTime = task.recurrence.time != null,
            intervalValue = task.recurrence.time?.value?.toString().orEmpty(),
            intervalUnit = task.recurrence.time?.unit ?: IntervalUnit.MONTHS,
            byMeter = task.recurrence.meter != null,
            meterInterval = task.recurrence.meter?.toString().orEmpty(),
            advanceDays = task.advanceDays,
            remindersEnabled = task.remindersEnabled,
            repeatOverdue = task.repeatOverdue,
        )
    }
}

data class TaskFormUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val fields: TaskFormFields = TaskFormFields(),
    /** Repetition by meter is offered only when the item has a meter (RF-05). */
    val meterUnit: String? = null,
    val errors: Set<TaskError> = emptySet(),
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    val deleteDialog: TaskDeleteDialog? = null,
    /** Saved, deleted or merged: the screen closes. */
    val done: Boolean = false,
    /** `r` from Settings: 0 means overdue notices never repeat, whatever the task says. */
    val settingsOverdueRepeatDays: Int = 0,
    /** "Te avisaré…": null while loading or while the repetition is incomplete. */
    val preview: NoticePreview? = null,
)

@HiltViewModel
class TaskFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val items: ItemRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val settings: SettingsRepository,
    private val saveTask: SaveTask,
    private val deleteTask: DeleteTask,
    private val mergeTasks: MergeTasks,
    private val permissionRequester: NotificationPermissionRequester,
    private val time: TimeProvider,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<TaskFormDestination>()
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, TaskFormFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, TaskFormFields.serializer())

    private val fields = MutableStateFlow(fieldsDraft.get())
    private val meterUnit = MutableStateFlow<String?>(null)
    private val status = MutableStateFlow(Status())
    private val previewContext = MutableStateFlow<PreviewContext?>(null)

    /** What the notice preview needs besides the fields. */
    private data class PreviewContext(val lastEntry: LocalDate?, val overdueRepeatDays: Int, val notifyTime: LocalTime)

    private data class Status(
        val errors: Set<TaskError> = emptySet(),
        val saving: Boolean = false,
        val deleteDialog: TaskDeleteDialog? = null,
        val done: Boolean = false,
    )

    val uiState: StateFlow<TaskFormUiState> = combine(fields, meterUnit, status, previewContext) { current, unit, st, context ->
        TaskFormUiState(
            loading = current == null,
            isNew = route.taskId == null,
            fields = current ?: TaskFormFields(),
            meterUnit = unit,
            errors = st.errors,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            deleteDialog = st.deleteDialog,
            done = st.done,
            settingsOverdueRepeatDays = context?.overdueRepeatDays ?: 0,
            preview = if (current != null && context != null && current.hasValidRepetition) preview(current, context) else null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskFormUiState(isNew = route.taskId == null))

    init {
        viewModelScope.launch {
            meterUnit.value = items.get(route.itemId)?.meterUnit
            val current = settings.current()
            val lastEntry = route.taskId?.let { DueDateCalculator.lastEntry(entries.getByTask(it))?.date }
            previewContext.value = PreviewContext(lastEntry, current.overdueRepeatDays, current.notifyTime)
            // After process death the draft is already in SavedStateHandle.
            if (fields.value == null) {
                val taskId = route.taskId
                val loaded = if (taskId == null) {
                    TaskFormFields(advanceDays = current.defaultAdvanceDays)
                } else {
                    TaskFormFields.from(tasks.get(taskId) ?: return@launch)
                }
                initialDraft.set(loaded)
                setFields(loaded)
            }
        }
    }

    fun onNameChange(value: String) = edit(TaskError.NAME_REQUIRED, TaskError.DUPLICATE_NAME) { it.copy(name = value) }

    fun onByTimeChange(enabled: Boolean) = edit(TaskError.INVALID_TIME_INTERVAL) { it.copy(byTime = enabled) }

    fun onIntervalValueChange(value: String) =
        edit(TaskError.INVALID_TIME_INTERVAL) { it.copy(intervalValue = value.filter(Char::isDigit).take(3)) }

    fun onIntervalUnitChange(unit: IntervalUnit) = edit { it.copy(intervalUnit = unit) }

    fun onByMeterChange(enabled: Boolean) =
        edit(TaskError.INVALID_METER_INTERVAL, TaskError.ITEM_HAS_NO_METER) { it.copy(byMeter = enabled) }

    fun onMeterIntervalChange(value: String) =
        edit(TaskError.INVALID_METER_INTERVAL) { it.copy(meterInterval = value.filter(Char::isDigit).take(7)) }

    fun onAdvanceDaysChange(days: Int) = edit(TaskError.INVALID_ADVANCE_DAYS) { it.copy(advanceDays = days) }

    fun onRemindersEnabledChange(enabled: Boolean) = edit { it.copy(remindersEnabled = enabled) }

    fun onRepeatOverdueChange(enabled: Boolean) = edit { it.copy(repeatOverdue = enabled) }

    fun onSave() {
        val current = fields.value ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = saveTask(
                TaskDraft(
                    taskId = route.taskId,
                    itemId = route.itemId,
                    name = current.name,
                    recurrence = current.recurrence(),
                    advanceDays = current.advanceDays,
                    remindersEnabled = current.remindersEnabled,
                    repeatOverdue = current.repeatOverdue,
                ),
            )
            when (result) {
                is SaveTaskResult.Saved -> {
                    if (current.repeats && current.remindersEnabled) permissionRequester.requestIfNeeded()
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, done = true) }
                }
                is SaveTaskResult.Invalid -> status.update { it.copy(saving = false, errors = result.errors) }
            }
        }
    }

    fun onDeleteRequest() {
        val taskId = route.taskId ?: return
        viewModelScope.launch {
            val count = entries.countByTask(taskId)
            val dialog = if (count == 0) {
                TaskDeleteDialog.ConfirmDelete
            } else {
                val targets = tasks.getByItem(route.itemId).filter { it.id != taskId }
                if (targets.isEmpty()) TaskDeleteDialog.CannotDelete(count) else TaskDeleteDialog.Merge(count, targets)
            }
            status.update { it.copy(deleteDialog = dialog) }
        }
    }

    fun onDeleteDismiss() {
        status.update { it.copy(deleteDialog = null) }
    }

    fun onDeleteConfirm() {
        val taskId = route.taskId ?: return
        status.update { it.copy(deleteDialog = null) }
        viewModelScope.launch {
            when (deleteTask(taskId)) {
                DeleteTaskResult.Deleted, DeleteTaskResult.NotFound -> status.update { it.copy(done = true) }
                // Someone recorded an entry meanwhile: offer the merge instead.
                is DeleteTaskResult.HasEntries -> onDeleteRequest()
            }
        }
    }

    fun onMergeInto(targetTaskId: Long) {
        val taskId = route.taskId ?: return
        status.update { it.copy(deleteDialog = null) }
        viewModelScope.launch {
            if (mergeTasks(taskId, targetTaskId) == MergeTasksResult.Merged) status.update { it.copy(done = true) }
        }
    }

    private fun preview(current: TaskFormFields, context: PreviewContext) = NoticePreview.of(
        recurrence = current.recurrence(),
        remindersEnabled = current.remindersEnabled,
        advanceDays = current.advanceDays,
        repeatOverdue = current.repeatOverdue,
        lastEntry = context.lastEntry,
        today = time.today(),
        settingsOverdueRepeatDays = context.overdueRepeatDays,
        notifyTime = context.notifyTime,
    )

    private fun edit(vararg clears: TaskError, transform: (TaskFormFields) -> TaskFormFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: TaskFormFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "taskFormFields"
        const val KEY_INITIAL = "taskFormInitial"
    }
}
