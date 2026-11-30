package cl.francisco.bitacora.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.HistoryMonth
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.usecase.ObserveHistory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** An item chip of the history filter: items of the chosen category that have entries. */
data class HistoryItemChip(val itemId: Long, val name: String, val emoji: String)

data class HistoryUiState(
    val loading: Boolean = true,
    val query: String = "",
    /** Null means every category. */
    val categoryFilter: Long? = null,
    /** Null means every item of the category. */
    val itemFilter: Long? = null,
    val categories: List<Category> = emptyList(),
    val items: List<HistoryItemChip> = emptyList(),
    val months: List<HistoryMonth> = emptyList(),
) {
    val isFiltered: Boolean get() = query.isNotBlank() || categoryFilter != null || itemFilter != null
}

/** The global history, its search and its filters (RF-21, RF-22). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeHistory: ObserveHistory,
    categories: CategoryRepository,
) : ViewModel() {

    private val query = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val categoryFilter = savedStateHandle.getStateFlow<Long?>(KEY_CATEGORY, null)
    private val itemFilter = savedStateHandle.getStateFlow<Long?>(KEY_ITEM, null)

    val uiState: StateFlow<HistoryUiState> = combine(
        query.flatMapLatest { observeHistory(it) },
        categories.observeAll(),
        query,
        categoryFilter,
        itemFilter,
    ) { entries, allCategories, currentQuery, category, item ->
        val itemChips = if (category == null) {
            emptyList()
        } else {
            entries.filter { it.categoryId == category }
                .distinctBy { it.entry.itemId }
                .map { HistoryItemChip(it.entry.itemId, it.itemName, it.emoji) }
                .sortedBy { it.name.lowercase() }
        }
        // An item filter only applies inside its category.
        val activeItem = item?.takeIf { id -> itemChips.any { it.itemId == id } }
        HistoryUiState(
            loading = false,
            query = currentQuery,
            categoryFilter = category,
            itemFilter = activeItem,
            categories = ObserveHistory.chipCategories(entries, allCategories, category),
            items = itemChips,
            months = ObserveHistory.months(entries, category, activeItem),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun onQueryChange(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    fun onCategoryFilterChange(categoryId: Long?) {
        savedStateHandle[KEY_CATEGORY] = categoryId
        savedStateHandle[KEY_ITEM] = null
    }

    fun onItemFilterChange(itemId: Long?) {
        savedStateHandle[KEY_ITEM] = itemId
    }

    private companion object {
        const val KEY_QUERY = "historyQuery"
        const val KEY_CATEGORY = "historyCategory"
        const val KEY_ITEM = "historyItem"
    }
}
