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
import cl.francisco.bitacora.domain.model.CategorySuggestion
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.repository.CategoryRepository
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
) {
    fun date(taskName: String): LocalDate? = dates[taskName]?.let(LocalDate::ofEpochDay)
}

data class StartingPointUiState(
    val loading: Boolean = true,
    /** Null once loaded means the template does not exist. */
    val template: ItemTemplate? = null,
    val categories: List<Category> = emptyList(),
    /** The template's category when the user does not have it: offered as "(nueva)". */
    val missingCategory: CategorySuggestion? = null,
    val fields: StartingPointFields? = null,
    val errors: Set<StartingPointError> = emptySet(),
    /** Answers with a problem, by task name. */
    val wrongTasks: Set<String> = emptySet(),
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
) : ViewModel() {

    private val template = catalog.find(savedStateHandle.toRoute<StartingPointDestination>().templateId)
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, StartingPointFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, StartingPointFields.serializer())
    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())

    private data class Status(
        val errors: Set<StartingPointError> = emptySet(),
        val wrongTasks: Set<String> = emptySet(),
        val saving: Boolean = false,
        val createdItemId: Long? = null,
    )

    val uiState: StateFlow<StartingPointUiState> = combine(categories.observeAll(), fields, status) { all, current, st ->
        StartingPointUiState(
            loading = template != null && current == null,
            template = template,
            categories = all,
            missingCategory = template?.category?.takeIf { it.isMissingFrom(all) },
            fields = current,
            errors = st.errors,
            wrongTasks = st.wrongTasks,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            createdItemId = st.createdItemId,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartingPointUiState(today = time.today()))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (template != null && fields.value == null) viewModelScope.launch { load(template) }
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

    fun onSave() {
        val current = fields.value ?: return
        val chosen = template ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = createFromTemplate(
                StartingPointDraft(
                    template = chosen,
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
                    it.copy(saving = false, errors = result.errors, wrongTasks = result.taskNames)
                }
            }
        }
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
    }
}
