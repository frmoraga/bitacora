package cl.francisco.bitacora.feature.entries

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.ItemSummary
import cl.francisco.bitacora.domain.text.TextNormalizer
import cl.francisco.bitacora.domain.usecase.ItemListData
import cl.francisco.bitacora.domain.usecase.ObserveItemList
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class PickItemUiState(
    val loading: Boolean = true,
    val query: String = "",
    val items: List<ItemSummary> = emptyList(),
    val hasItems: Boolean = false,
    val today: LocalDate,
)

/** "Registrar" from Upcoming: choose the item first, with search and recent ones on top. */
@HiltViewModel
class PickItemViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeItemList: ObserveItemList,
    private val time: TimeProvider,
) : ViewModel() {

    private val query = savedStateHandle.getStateFlow(KEY_QUERY, "")

    val uiState: StateFlow<PickItemUiState> = combine(observeItemList(), query) { data, currentQuery ->
        PickItemUiState(
            loading = false,
            query = currentQuery,
            items = candidates(data, currentQuery),
            hasItems = data.items.any { !it.archived },
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickItemUiState(today = time.today()))

    fun onQueryChange(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    companion object {
        private const val KEY_QUERY = "query"

        /** Active items matching [query], the ones used most recently first. */
        fun candidates(data: ItemListData, query: String): List<ItemSummary> {
            val needle = TextNormalizer.normalize(query)
            val categories = data.categories.associateBy { it.id }
            return data.items
                .asSequence()
                .filter { !it.archived }
                .filter { needle.isEmpty() || TextNormalizer.normalize(it.name).contains(needle) }
                .mapNotNull { item -> categories[item.categoryId]?.let { ItemSummary(item, it, data.lastActivities[item.id]) } }
                .sortedWith(
                    compareByDescending<ItemSummary> { it.lastActivity?.date }
                        .thenBy { TextNormalizer.normalize(it.item.name) },
                )
                .toList()
        }
    }
}
