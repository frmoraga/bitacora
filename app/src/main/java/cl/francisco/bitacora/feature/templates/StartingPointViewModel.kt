package cl.francisco.bitacora.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.templates.TemplateCatalog
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.CategorySuggestion
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TemplateTask
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.usecase.CreateFromTemplate
import cl.francisco.bitacora.domain.usecase.CreateFromTemplateResult
import cl.francisco.bitacora.domain.usecase.StartingPointAnswer
import cl.francisco.bitacora.domain.usecase.StartingPointDraft
import cl.francisco.bitacora.domain.usecase.StartingPointError
import cl.francisco.bitacora.navigation.StartingPointDestination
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
import javax.inject.Inject

/** What the user typed, kept in SavedStateHandle. Answers are keyed by task name. */
@Serializable
data class StartingPointFields(
    val name: String,
    val categoryId: Long? = null,
    /** The template's category, which does not exist yet, is chosen: it is created on save. */
    val newCategory: Boolean = false,
    /** Epoch days: when it was last done, or when it expires. */
    val dates: Map<String, Long> = emptyMap(),
    /** Digits only. */
    val meters: Map<String, String> = emptyMap(),
    val currentMeter: String = "",
    /** Repetitions changed with "Cambiar", by task name. */
    val changes: Map<String, TaskChange> = emptyMap(),
) {
    fun date(taskName: String): LocalDate? = dates[taskName]?.let(LocalDate::ofEpochDay)

    /** The template with the changed repetitions applied: what gets created. */
    fun applyTo(template: ItemTemplate): ItemTemplate =
        template.copy(tasks = template.tasks.map { task -> changes[task.name]?.applyTo(task) ?: task })
}

/**
 * A template task's repetition as typed in "Cambiar": only the values of what the template
 * already has (time, meter) change, plus the advance notice. Numbers stay as typed text.
 */
@Serializable
data class TaskChange(
    val intervalValue: String = "",
    val intervalUnit: IntervalUnit = IntervalUnit.MONTHS,
    val meterInterval: String = "",
    val advanceDays: Int,
) {
    fun applyTo(task: TemplateTask): TemplateTask = task.copy(
        recurrence = Recurrence(
            time = task.recurrence.time?.let { TimeInterval(intervalValue.toIntOrNull() ?: 0, intervalUnit) },
            meter = task.recurrence.meter?.let { meterInterval.toLongOrNull() ?: 0 },
        ),
        advanceDays = advanceDays,
    )

    companion object {
        /** The template's values, before any change. */
        fun from(task: TemplateTask, defaultAdvanceDays: Int) = TaskChange(
            intervalValue = task.recurrence.time?.value?.toString().orEmpty(),
            intervalUnit = task.recurrence.time?.unit ?: IntervalUnit.MONTHS,
            meterInterval = task.recurrence.meter?.toString().orEmpty(),
            advanceDays = task.advanceDays ?: defaultAdvanceDays,
        )
    }
}

data class StartingPointUiState(
    val loading: Boolean = true,
    /** Null once loaded means the template does not exist. With the changed repetitions applied. */
    val template: ItemTemplate? = null,
    val categories: List<Category> = emptyList(),
    /** The template's category when the user does not have it: offered as "(nueva)". */
    val missingCategory: CategorySuggestion? = null,
    val fields: StartingPointFields? = null,
    val errors: Set<StartingPointError> = emptySet(),
    /** Answers with a problem, by task name. */
    val wrongTasks: Set<String> = emptySet(),
    /** Tasks whose changed repetition is wrong. */
    val wrongRepetitions: Set<String> = emptySet(),
    /** For template tasks without their own advance notice. */
    val defaultAdvanceDays: Int = AppSettings().defaultAdvanceDays,
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    /** Set once created: the screen opens the new item. */
    val createdItemId: Long? = null,
    val today: LocalDate,
)

/** "Punto de partida" (RF-02): name, category and the optional answers of a template. */
@HiltViewModel
class StartingPointViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalog: TemplateCatalog,
    private val categories: CategoryRepository,
    private val createFromTemplate: CreateFromTemplate,
    private val permissionRequester: NotificationPermissionRequester,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val template = catalog.find(savedStateHandle.toRoute<StartingPointDestination>().templateId)
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, StartingPointFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, StartingPointFields.serializer())
    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())
    private val defaultAdvanceDays = MutableStateFlow(AppSettings().defaultAdvanceDays)

    private data class Status(
        val errors: Set<StartingPointError> = emptySet(),
        val wrongTasks: Set<String> = emptySet(),
        val wrongRepetitions: Set<String> = emptySet(),
        val saving: Boolean = false,
        val createdItemId: Long? = null,
    )

    val uiState: StateFlow<StartingPointUiState> = combine(
        categories.observeAll(),
        fields,
        status,
        defaultAdvanceDays,
    ) { all, current, st, advance ->
        StartingPointUiState(
            loading = template != null && current == null,
            template = template?.let { current?.applyTo(it) ?: it },
            categories = all,
            missingCategory = template?.category?.takeIf { it.isMissingFrom(all) },
            fields = current,
            errors = st.errors,
            wrongTasks = st.wrongTasks,
            wrongRepetitions = st.wrongRepetitions,
            defaultAdvanceDays = advance,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            createdItemId = st.createdItemId,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartingPointUiState(today = time.today()))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (template != null && fields.value == null) viewModelScope.launch { load(template) }
        viewModelScope.launch { defaultAdvanceDays.value = settings.current().defaultAdvanceDays }
    }

    /** The template's category is preselected: the existing one with its name, or a new one. */
    private suspend fun load(template: ItemTemplate) {
        val existing = categories.findByName(template.categoryName)
        val loaded = StartingPointFields(name = template.name, categoryId = existing?.id, newCategory = existing == null)
        initialDraft.set(loaded)
        setFields(loaded)
    }

    fun onNameChange(value: String) {
        val limited = if (value.codePointCount(0, value.length) > Item.NAME_MAX_LENGTH) {
            value.substring(0, value.offsetByCodePoints(0, Item.NAME_MAX_LENGTH))
        } else {
            value
        }
        edit(StartingPointError.NAME_REQUIRED, StartingPointError.NAME_TOO_LONG) { it.copy(name = limited) }
    }

    fun onCategoryChange(categoryId: Long) = edit(StartingPointError.CATEGORY_REQUIRED) {
        it.copy(categoryId = categoryId, newCategory = false)
    }

    /** Chooses the template's category that does not exist yet. */
    fun onNewCategoryChoose() = edit(StartingPointError.CATEGORY_REQUIRED) { it.copy(categoryId = null, newCategory = true) }

    /** Null clears the answer. */
    fun onDateChange(taskName: String, date: LocalDate?) = editTask(taskName) { current ->
        current.copy(dates = if (date == null) current.dates - taskName else current.dates + (taskName to date.toEpochDay()))
    }

    fun onMeterChange(taskName: String, value: String) = editTask(taskName) { current ->
        val digits = value.filter(Char::isDigit).take(MAX_METER_DIGITS)
        current.copy(meters = if (digits.isEmpty()) current.meters - taskName else current.meters + (taskName to digits))
    }

    fun onCurrentMeterChange(value: String) = edit(StartingPointError.NEGATIVE_METER) {
        it.copy(currentMeter = value.filter(Char::isDigit).take(MAX_METER_DIGITS))
    }

    fun onIntervalValueChange(taskName: String, value: String) =
        editChange(taskName) { it.copy(intervalValue = value.filter(Char::isDigit).take(MAX_INTERVAL_DIGITS)) }

    fun onIntervalUnitChange(taskName: String, unit: IntervalUnit) = editChange(taskName) { it.copy(intervalUnit = unit) }

    fun onMeterIntervalChange(taskName: String, value: String) =
        editChange(taskName) { it.copy(meterInterval = value.filter(Char::isDigit).take(MAX_METER_INTERVAL_DIGITS)) }

    fun onAdvanceDaysChange(taskName: String, days: Int) = editChange(taskName) { it.copy(advanceDays = days) }

    fun onSave() {
        val current = fields.value ?: return
        val chosen = template ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = createFromTemplate(
                StartingPointDraft(
                    template = current.applyTo(chosen),
                    name = current.name,
                    categoryId = current.categoryId,
                    newCategory = chosen.category.takeIf { current.categoryId == null && current.newCategory },
                    answers = chosen.askedTasks.map { task ->
                        StartingPointAnswer(task.name, current.date(task.name), current.meters[task.name]?.toLongOrNull())
                    },
                    currentMeter = current.currentMeter.toLongOrNull(),
                    initialEntryDetail = catalog.initialEntryDetail,
                ),
            )
            when (result) {
                is CreateFromTemplateResult.Created -> {
                    if (result.reminds) permissionRequester.requestIfNeeded()
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, createdItemId = result.itemId) }
                }
                is CreateFromTemplateResult.Invalid -> status.update {
                    it.copy(
                        saving = false,
                        errors = result.errors,
                        wrongTasks = result.taskNames,
                        wrongRepetitions = result.repetitionTaskNames,
                    )
                }
            }
        }
    }

    /** The first change of a task starts from the template's values. */
    private fun editChange(taskName: String, transform: (TaskChange) -> TaskChange) {
        val task = template?.tasks?.firstOrNull { it.name == taskName } ?: return
        edit(StartingPointError.INVALID_REPETITION) { current ->
            val change = current.changes[taskName] ?: TaskChange.from(task, defaultAdvanceDays.value)
            current.copy(changes = current.changes + (taskName to transform(change)))
        }
        status.update { it.copy(wrongRepetitions = it.wrongRepetitions - taskName) }
    }

    private fun editTask(taskName: String, transform: (StartingPointFields) -> StartingPointFields) {
        edit(transform = transform)
        status.update { it.copy(wrongTasks = it.wrongTasks - taskName) }
    }

    private fun edit(vararg clears: StartingPointError, transform: (StartingPointFields) -> StartingPointFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: StartingPointFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "startingPointFields"
        const val KEY_INITIAL = "startingPointInitial"
        const val MAX_METER_DIGITS = 9
        const val MAX_INTERVAL_DIGITS = 3
        const val MAX_METER_INTERVAL_DIGITS = 7
    }
}
