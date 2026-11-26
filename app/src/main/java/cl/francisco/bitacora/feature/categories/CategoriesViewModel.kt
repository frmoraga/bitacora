package cl.francisco.bitacora.feature.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.usecase.MoveCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A category with how many items it has, archived ones included. */
data class CategoryRow(val category: Category, val items: Int)

data class CategoriesUiState(
    val loading: Boolean = true,
    /** In their order, the one every list uses. */
    val rows: List<CategoryRow> = emptyList(),
)

/** Categories in Settings (RF-31): the list and its order. */
@HiltViewModel
class CategoriesViewModel @Inject constructor(
    categories: CategoryRepository,
    items: ItemRepository,
    private val moveCategory: MoveCategory,
) : ViewModel() {

    val uiState: StateFlow<CategoriesUiState> = combine(categories.observeAll(), items.observeAll(includeArchived = true)) { all, allItems ->
        val counts = allItems.groupingBy { it.categoryId }.eachCount()
        CategoriesUiState(loading = false, rows = all.map { CategoryRow(it, counts[it.id] ?: 0) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun onMove(categoryId: Long, up: Boolean) {
        viewModelScope.launch { moveCategory(categoryId, up) }
    }
}
