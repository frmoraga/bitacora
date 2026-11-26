package cl.francisco.bitacora.feature.reminders

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.usecase.CompleteReminder
import cl.francisco.bitacora.domain.usecase.DeleteReminder
import cl.francisco.bitacora.domain.usecase.ManualReminderDraft
import cl.francisco.bitacora.domain.usecase.ReminderError
import cl.francisco.bitacora.domain.usecase.SaveManualReminder
import cl.francisco.bitacora.domain.usecase.SaveReminderResult
import cl.francisco.bitacora.navigation.ReminderFormDestination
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

/** What the user typed (RF-12), kept in SavedStateHandle. */
@Serializable
data class ReminderFormFields(
    val title: String = "",
    val taskId: Long? = null,
    val dateEpochDay: Long? = null,
    /** Minutes since midnight. */
    val timeMinutes: Int? = null,
    val advanceDays: Int = 7,
    /** Once the user picks the advance days, adding a time no longer suggests "1 day". */
    val advanceDaysTouched: Boolean = false,
    val advanceMinutes: Int = Reminder.DEFAULT_ADVANCE_MINUTES,
    val note: String = "",
) {
    val date: LocalDate? get() = dateEpochDay?.let(LocalDate::ofEpochDay)

    val time: LocalTime? get() = timeMinutes?.let { LocalTime.of(it / 60, it % 60) }
}

data class ReminderFormUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val itemName: String = "",
    val itemEmoji: String = "",
    val tasks: List<Task> = emptyList(),
    val fields: ReminderFormFields = ReminderFormFields(),
    val errors: Set<ReminderError> = emptySet(),
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    val confirmDelete: Boolean = false,
    /** Saved, deleted or done: the screen closes. */
    val done: Boolean = false,
    val today: LocalDate,
)

@HiltViewModel
class ReminderFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    items: ItemRepository,
    categories: CategoryRepository,
    tasks: TaskRepository,
    private val reminders: ReminderRepository,
    private val settings: SettingsRepository,
    private val saveManualReminder: SaveManualReminder,
    private val deleteReminder: DeleteReminder,
    private val completeReminder: CompleteReminder,
    private val permissionRequester: NotificationPermissionRequester,
    private val time: TimeProvider,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ReminderFormDestination>()
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, ReminderFormFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, ReminderFormFields.serializer())
    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())

    private data class Status(
        val errors: Set<ReminderError> = emptySet(),
        val saving: Boolean = false,
        val confirmDelete: Boolean = false,
        val done: Boolean = false,
    )

    private val context = combine(
        items.observe(route.itemId),
        categories.observeAll(),
        tasks.observeByItem(route.itemId),
    ) { item, all, itemTasks ->
        Triple(item?.name.orEmpty(), item?.emoji ?: all.firstOrNull { it.id == item?.categoryId }?.emoji.orEmpty(), itemTasks)
    }

    val uiState: StateFlow<ReminderFormUiState> = combine(context, fields, status) { (name, emoji, itemTasks), current, st ->
        ReminderFormUiState(
            loading = current == null,
            isNew = route.reminderId == null,
            itemName = name,
            itemEmoji = emoji,
            tasks = itemTasks,
            fields = current ?: ReminderFormFields(),
            errors = st.errors,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            confirmDelete = st.confirmDelete,
            done = st.done,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderFormUiState(isNew = route.reminderId == null, today = time.today()))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (fields.value == null) {
            viewModelScope.launch {
                val loaded = route.reminderId?.let { id ->
                    val reminder = reminders.get(id)?.takeIf { it.source == ReminderSource.MANUAL } ?: return@launch
                    ReminderFormFields(
                        title = reminder.title.orEmpty(),
                        taskId = reminder.taskId,
                        dateEpochDay = reminder.dueDate?.toEpochDay(),
                        timeMinutes = reminder.dueTime?.let { it.hour * 60 + it.minute },
                        advanceDays = reminder.advanceDays,
                        advanceDaysTouched = true,
                        advanceMinutes = reminder.advanceMinutes ?: Reminder.DEFAULT_ADVANCE_MINUTES,
                        note = reminder.note.orEmpty(),
                    )
                } ?: ReminderFormFields(
                    title = route.taskId?.let { tasks.get(it)?.name }.orEmpty(),
                    taskId = route.taskId,
                    advanceDays = settings.current().defaultAdvanceDays,
                )
                initialDraft.set(loaded)
                setFields(loaded)
            }
        }
    }

    fun onTitleChange(value: String) = edit(ReminderError.TITLE_REQUIRED) { it.copy(title = value) }

    /** Choosing a task fills an empty title with its name. */
    fun onTaskChange(taskId: Long?) {
        val taskName = uiState.value.tasks.firstOrNull { it.id == taskId }?.name
        edit(ReminderError.TASK_NOT_FOUND, ReminderError.TITLE_REQUIRED) {
            it.copy(taskId = taskId, title = if (it.title.isBlank() && taskName != null) taskName else it.title)
        }
    }

    fun onDateChange(date: LocalDate) = edit(ReminderError.DATE_REQUIRED) { it.copy(dateEpochDay = date.toEpochDay()) }

    /** With a time the advance notice is suggested as 1 day: the day before (SPEC §5.11). */
    fun onTimeChange(time: LocalTime?) = edit(ReminderError.INVALID_ADVANCE_MINUTES) {
        val suggestDayBefore = time != null && it.timeMinutes == null && !it.advanceDaysTouched
        it.copy(
            timeMinutes = time?.let { t -> t.hour * 60 + t.minute },
            advanceDays = if (suggestDayBefore) 1 else it.advanceDays,
        )
    }

    fun onAdvanceDaysChange(days: Int) =
        edit(ReminderError.INVALID_ADVANCE_DAYS) { it.copy(advanceDays = days, advanceDaysTouched = true) }

    fun onAdvanceMinutesChange(minutes: Int) = edit(ReminderError.INVALID_ADVANCE_MINUTES) { it.copy(advanceMinutes = minutes) }

    fun onNoteChange(value: String) = edit { it.copy(note = value) }

    fun onSave() {
        val current = fields.value ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = saveManualReminder(
                ManualReminderDraft(
                    reminderId = route.reminderId,
                    itemId = route.itemId,
                    taskId = current.taskId,
                    title = current.title,
                    dueDate = current.date,
                    dueTime = current.time,
                    advanceDays = current.advanceDays,
                    advanceMinutes = current.advanceMinutes,
                    note = current.note,
                ),
            )
            when (result) {
                is SaveReminderResult.Saved -> {
                    permissionRequester.requestIfNeeded()
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, done = true) }
                }
                is SaveReminderResult.Invalid -> status.update { it.copy(saving = false, errors = result.errors) }
            }
        }
    }

    fun onMarkDone() {
        val id = route.reminderId ?: return
        viewModelScope.launch {
            completeReminder(id)
            status.update { it.copy(done = true) }
        }
    }

    fun onDeleteRequest() = status.update { it.copy(confirmDelete = true) }

    fun onDeleteDismiss() = status.update { it.copy(confirmDelete = false) }

    fun onDeleteConfirm() {
        val id = route.reminderId ?: return
        status.update { it.copy(confirmDelete = false) }
        viewModelScope.launch {
            deleteReminder(id)
            status.update { it.copy(done = true) }
        }
    }

    private fun edit(vararg clears: ReminderError, transform: (ReminderFormFields) -> ReminderFormFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: ReminderFormFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "reminderFormFields"
        const val KEY_INITIAL = "reminderFormInitial"
    }
}
