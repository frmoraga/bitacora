package cl.francisco.bitacora.feature.categories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.usecase.CategoryDraft
import cl.francisco.bitacora.domain.usecase.CategoryError
import cl.francisco.bitacora.domain.usecase.DeleteCategory
import cl.francisco.bitacora.domain.usecase.DeleteCategoryResult
import cl.francisco.bitacora.domain.usecase.SaveCategory
import cl.francisco.bitacora.domain.usecase.SaveCategoryResult
import cl.francisco.bitacora.navigation.CategoryFormDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** What the user typed; saved in SavedStateHandle. */
@Serializable
data class CategoryFormFields(
    val name: String = "",
    val emoji: String = DEFAULT_EMOJI,
    val sensitive: Boolean = false,
) {
    companion object {
        const val DEFAULT_EMOJI = "📁"
    }
}

/** What deleting would do: ask first, or explain why it cannot (RF-31). */
sealed interface CategoryDeletion {
    data object Confirm : CategoryDeletion

    data class Blocked(val items: Int) : CategoryDeletion
}

data class CategoryFormUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val fields: CategoryFormFields = CategoryFormFields(),
    val errors: Set<CategoryError> = emptySet(),
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    val deletion: CategoryDeletion? = null,
    /** Saved or deleted: the screen closes. */
    val closed: Boolean = false,
)

/** Create or edit a category: name, emoji and whether it is sensitive (RF-31). */
@HiltViewModel
class CategoryFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val categories: CategoryRepository,
    private val saveCategory: SaveCategory,
    private val deleteCategory: DeleteCategory,
) : ViewModel() {

    private val categoryId = savedStateHandle.toRoute<CategoryFormDestination>().categoryId
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, CategoryFormFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, CategoryFormFields.serializer())
    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())

    private data class Status(
        val errors: Set<CategoryError> = emptySet(),
        val saving: Boolean = false,
        val deletion: CategoryDeletion? = null,
        val closed: Boolean = false,
    )

    val uiState: StateFlow<CategoryFormUiState> = combine(fields, status) { current, st ->
        CategoryFormUiState(
            loading = current == null,
            isNew = categoryId == null,
            fields = current ?: CategoryFormFields(),
            errors = st.errors,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            deletion = st.deletion,
            closed = st.closed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoryFormUiState(isNew = categoryId == null))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (fields.value == null) viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val loaded = if (categoryId == null) {
            CategoryFormFields()
        } else {
            val category = categories.get(categoryId) ?: return
            CategoryFormFields(name = category.name, emoji = category.emoji, sensitive = category.isSensitive)
        }
        initialDraft.set(loaded)
        setFields(loaded)
    }

    fun onNameChange(value: String) {
        val limited = if (value.codePointCount(0, value.length) > Category.NAME_MAX_LENGTH) {
            value.substring(0, value.offsetByCodePoints(0, Category.NAME_MAX_LENGTH))
        } else {
            value
        }
        edit(CategoryError.NAME_REQUIRED, CategoryError.NAME_TOO_LONG, CategoryError.DUPLICATE_NAME) { it.copy(name = limited) }
    }

    fun onEmojiChange(value: String) = edit(CategoryError.EMOJI_REQUIRED, CategoryError.EMOJI_TOO_LONG) { it.copy(emoji = value) }

    fun onSensitiveChange(sensitive: Boolean) = edit { it.copy(sensitive = sensitive) }

    fun onSave() {
        val current = fields.value ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            when (val result = saveCategory(CategoryDraft(categoryId, current.name, current.emoji, current.sensitive))) {
                is SaveCategoryResult.Saved -> {
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, closed = true) }
                }
                is SaveCategoryResult.Invalid -> status.update { it.copy(saving = false, errors = result.errors) }
            }
        }
    }

    /** Only an empty category can be deleted: otherwise the dialog says how many items it has. */
    fun onDeleteRequest() {
        val id = categoryId ?: return
        viewModelScope.launch {
            val items = categories.countItems(id)
            status.update { it.copy(deletion = if (items == 0) CategoryDeletion.Confirm else CategoryDeletion.Blocked(items)) }
        }
    }

    fun onDeleteDismiss() = status.update { it.copy(deletion = null) }

    fun onDeleteConfirm() {
        val id = categoryId ?: return
        status.update { it.copy(deletion = null) }
        viewModelScope.launch {
            when (val result = deleteCategory(id)) {
                DeleteCategoryResult.Deleted, DeleteCategoryResult.NotFound -> status.update { it.copy(closed = true) }
                // An item arrived meanwhile.
                is DeleteCategoryResult.NotEmpty -> status.update { it.copy(deletion = CategoryDeletion.Blocked(result.items)) }
            }
        }
    }

    private fun edit(vararg clears: CategoryError, transform: (CategoryFormFields) -> CategoryFormFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: CategoryFormFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "categoryFormFields"
        const val KEY_INITIAL = "categoryFormInitial"
    }
}
