package cl.francisco.bitacora.feature.items

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.ItemSection
import cl.francisco.bitacora.domain.usecase.ObserveItemList
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class ItemsUiState(
    val loading: Boolean = true,
    val query: String = "",
    /** Null means every category. */
    val categoryFilter: Long? = null,
    val showArchived: Boolean = false,
    val categories: List<Category> = emptyList(),
    val sections: List<ItemSection> = emptyList(),
    /** False until the first item exists: the screen then invites to add one. */
    val hasItems: Boolean = false,
    val today: LocalDate,
)

@HiltViewModel
class ItemsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeItemList: ObserveItemList,
    private val time: TimeProvider,
) : ViewModel() {

    private val query = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val categoryFilter = savedStateHandle.getStateFlow<Long?>(KEY_CATEGORY, null)
    private val showArchived = savedStateHandle.getStateFlow(KEY_SHOW_ARCHIVED, false)

    val uiState: StateFlow<ItemsUiState> = combine(
        observeItemList(),
        query,
        categoryFilter,
        showArchived,
    ) { data, currentQuery, category, archived ->
        ItemsUiState(
            loading = false,
            query = currentQuery,
            categoryFilter = category,
            showArchived = archived,
            categories = ObserveItemList.chipCategories(data, archived, category),
            sections = ObserveItemList.sections(data, currentQuery, category, archived),
            hasItems = data.items.isNotEmpty(),
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItemsUiState(today = time.today()))

    fun onQueryChange(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    fun onCategoryFilterChange(categoryId: Long?) {
        savedStateHandle[KEY_CATEGORY] = categoryId
    }

    fun onShowArchivedChange(show: Boolean) {
        savedStateHandle[KEY_SHOW_ARCHIVED] = show
    }

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_CATEGORY = "categoryFilter"
        const val KEY_SHOW_ARCHIVED = "showArchived"
    }
}
