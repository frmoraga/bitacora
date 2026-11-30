package cl.francisco.bitacora.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.templates.TemplateCatalog
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.text.TextNormalizer
import cl.francisco.bitacora.navigation.TemplatePickerDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Templates of one category, with the user's emoji for it when they have it. */
data class TemplateGroup(val categoryName: String, val categoryEmoji: String, val templates: List<ItemTemplate>)

data class TemplatePickerUiState(
    val query: String = "",
    val groups: List<TemplateGroup> = emptyList(),
    /** Category filter of the item list, kept for "Elemento en blanco". */
    val categoryId: Long? = null,
)

/** "Nuevo elemento": blank or from a template, with a search (section 9, "Elementos"). */
@HiltViewModel
class TemplatePickerViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    catalog: TemplateCatalog,
    categories: CategoryRepository,
) : ViewModel() {

    private val categoryId = savedStateHandle.toRoute<TemplatePickerDestination>().categoryId
    private val query = savedStateHandle.getStateFlow(KEY_QUERY, "")

    val uiState: StateFlow<TemplatePickerUiState> = combine(categories.observeAll(), query) { all, currentQuery ->
        TemplatePickerUiState(currentQuery, groups(catalog.templates, all, currentQuery), categoryId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TemplatePickerUiState(categoryId = categoryId))

    fun onQueryChange(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    companion object {
        private const val KEY_QUERY = "templateQuery"

        /**
         * Templates in catalog order, grouped by category. [query] matches the template, its
         * category or its tasks, ignoring case and accents.
         */
        fun groups(templates: List<ItemTemplate>, categories: List<Category>, query: String): List<TemplateGroup> {
            val needle = TextNormalizer.normalize(query.trim())
            return templates
                .filter { needle.isEmpty() || it.matches(needle) }
                .groupBy { it.categoryName }
                .map { (name, inGroup) ->
                    val suggestion = inGroup.first().category
                    val emoji = categories.firstOrNull(suggestion::matches)?.emoji ?: suggestion.emoji
                    TemplateGroup(name, emoji, inGroup)
                }
        }

        private fun ItemTemplate.matches(needle: String): Boolean =
            (listOf(name, categoryName) + tasks.map { it.name }).any { TextNormalizer.normalize(it).contains(needle) }
    }
}
