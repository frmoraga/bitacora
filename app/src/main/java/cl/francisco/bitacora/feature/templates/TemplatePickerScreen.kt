package cl.francisco.bitacora.feature.templates

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.SearchField
import cl.francisco.bitacora.core.ui.components.SectionHeader
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.CategorySuggestion
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.TemplateTask

@Composable
fun TemplatePickerRoute(
    onBack: () -> Unit,
    onBlank: (categoryId: Long?) -> Unit,
    onTemplate: (templateId: String) -> Unit,
    viewModel: TemplatePickerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TemplatePickerScreen(
        state = state,
        onBack = onBack,
        onBlank = { onBlank(state.categoryId) },
        onTemplate = onTemplate,
        onQueryChange = viewModel::onQueryChange,
    )
}

/** A search, "Elemento en blanco" and then the templates by category (SPEC §13). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatePickerScreen(
    state: TemplatePickerUiState,
    onBack: () -> Unit,
    onBlank: () -> Unit,
    onTemplate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onQueryChange: (String) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.template_picker_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
            item(key = "search") {
                SearchField(query = state.query, onQueryChange = onQueryChange, placeholder = stringResource(R.string.template_search_hint))
            }
            item(key = "blank") {
                ListItem(
                    onClick = onBlank,
                    leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.template_blank_hint)) },
                ) {
                    Text(stringResource(R.string.template_blank))
                }
                HorizontalDivider()
            }
            if (state.groups.isEmpty() && state.query.isNotBlank()) {
                item(key = "no-results") {
                    Text(
                        text = stringResource(R.string.template_no_results, state.query.trim()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            state.groups.forEach { group ->
                item(key = "group-${group.categoryName}") {
                    SectionHeader(stringResource(R.string.format_emoji_name, group.categoryEmoji, group.categoryName))
                }
                items(group.templates, key = { it.id }) { template ->
                    TemplateRow(template, onClick = { onTemplate(template.id) })
                }
            }
            item(key = "disclaimer") {
                Text(
                    text = stringResource(R.string.templates_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun TemplateRow(template: ItemTemplate, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { EmojiAvatar(template.emoji) },
        supportingContent = {
            Text(template.tasks.joinToString(", ") { it.name }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
    ) {
        Text(template.name)
    }
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun TemplatePickerScreenPreview() {
    val shower = ItemTemplate("shower", "Filtro de ducha", "🚿", CategorySuggestion("Hogar", "🏠"), listOf(TemplateTask("Cambio de filtro")))
    val car = ItemTemplate(
        "car",
        "Auto",
        "🚗",
        CategorySuggestion("Vehículos", "🚗"),
        listOf(TemplateTask("Cambio de aceite y filtro"), TemplateTask("Revisión técnica"), TemplateTask("Rotación de neumáticos")),
    )
    BitacoraTheme(dynamicColor = false) {
        TemplatePickerScreen(
            state = TemplatePickerUiState(
                groups = listOf(TemplateGroup("Hogar", "🏠", listOf(shower)), TemplateGroup("Vehículos", "🚗", listOf(car))),
            ),
            onBack = {},
            onBlank = {},
            onTemplate = {},
        )
    }
}
