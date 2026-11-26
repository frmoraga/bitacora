package cl.francisco.bitacora.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.templates.TemplateCatalog
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.text.TextNormalizer
import cl.francisco.bitacora.navigation.TemplatePickerDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Templates of one category, with the category's current emoji when it still exists. */
data class TemplateGroup(val categoryName: String, val categoryEmoji: String?, val templates: List<ItemTemplate>)

data class TemplatePickerUiState(
    val groups: List<TemplateGroup> = emptyList(),
    /** Category filter of the item list, kept for "Elemento en blanco". */
    val categoryId: Long? = null,
)

/** "Nuevo elemento": blank or from a template (section 9, "Elementos"). */
@HiltViewModel
class TemplatePickerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    catalog: TemplateCatalog,
    categories: CategoryRepository,
) : ViewModel() {

    private val categoryId = savedStateHandle.toRoute<TemplatePickerDestination>().categoryId

    val uiState: StateFlow<TemplatePickerUiState> = categories.observeAll()
        .map { all ->
            val emojis = all.associate { TextNormalizer.normalize(it.name) to it.emoji }
            val groups = catalog.templates
                .groupBy { it.categoryName }
                .map { (name, templates) -> TemplateGroup(name, emojis[TextNormalizer.normalize(name)], templates) }
            TemplatePickerUiState(groups, categoryId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TemplatePickerUiState(categoryId = categoryId))
}
