package cl.francisco.bitacora.feature.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.CategoryFilterChips
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.LabeledFab
import cl.francisco.bitacora.core.ui.components.SearchField
import cl.francisco.bitacora.core.ui.components.SectionHeader
import cl.francisco.bitacora.core.ui.components.SettingsActionButton
import cl.francisco.bitacora.core.ui.relativeDateText
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemSection
import cl.francisco.bitacora.domain.model.ItemSummary
import cl.francisco.bitacora.domain.model.LastActivity
import java.time.LocalDate

@Composable
fun ItemsRoute(
    onOpenSettings: () -> Unit,
    onOpenItem: (itemId: Long) -> Unit,
    onNewItem: (categoryId: Long?) -> Unit,
    onAddItem: () -> Unit,
    viewModel: ItemsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ItemsScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onCategoryFilterChange = viewModel::onCategoryFilterChange,
        onShowArchivedChange = viewModel::onShowArchivedChange,
        onOpenItem = onOpenItem,
        onNewItem = onNewItem,
        onOpenSettings = onOpenSettings,
        onAddItem = onAddItem,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(
    state: ItemsUiState,
    onQueryChange: (String) -> Unit,
    onCategoryFilterChange: (Long?) -> Unit,
    onShowArchivedChange: (Boolean) -> Unit,
    onOpenItem: (Long) -> Unit,
    onNewItem: (Long?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onAddItem: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_items)) },
                actions = {
                    if (state.hasItems) {
                        ArchivedMenu(showArchived = state.showArchived, onShowArchivedChange = onShowArchivedChange)
                    }
                    SettingsActionButton(onClick = onOpenSettings)
                },
            )
        },
        floatingActionButton = {
            if (state.hasItems) {
                LabeledFab(
                    text = stringResource(R.string.items_new),
                    icon = Icons.Filled.Add,
                    onClick = { onNewItem(state.categoryFilter) },
                )
            }
        },
    ) { innerPadding ->
        when {
            state.loading -> Unit
            !state.hasItems -> EmptyItems(
                onAdd = onAddItem,
                onUseTemplate = { onNewItem(null) },
                modifier = Modifier.padding(innerPadding),
            )
            else -> ItemList(
                state = state,
                contentPadding = innerPadding,
                onQueryChange = onQueryChange,
                onCategoryFilterChange = onCategoryFilterChange,
                onOpenItem = onOpenItem,
            )
        }
    }
}

@Composable
private fun ArchivedMenu(showArchived: Boolean, onShowArchivedChange: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.items_show_archived)) },
            trailingIcon = { Checkbox(checked = showArchived, onCheckedChange = null) },
            onClick = {
                onShowArchivedChange(!showArchived)
                expanded = false
            },
        )
    }
}

@Composable
private fun ItemList(
    state: ItemsUiState,
    contentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onCategoryFilterChange: (Long?) -> Unit,
    onOpenItem: (Long) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "search") {
            SearchField(query = state.query, onQueryChange = onQueryChange, placeholder = stringResource(R.string.items_search_hint))
        }
        item(key = "categories") {
            CategoryFilterChips(
                categories = state.categories,
                selected = state.categoryFilter,
                onSelect = onCategoryFilterChange,
            )
        }
        if (state.sections.isEmpty()) {
            item(key = "empty") {
                val text = if (state.query.isBlank()) {
                    stringResource(R.string.items_none_in_view)
                } else {
                    stringResource(R.string.items_no_results, state.query.trim())
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                )
            }
        }
        state.sections.forEach { section ->
            item(key = "category-${section.category.id}") {
                SectionHeader(text = stringResource(R.string.format_emoji_name, section.category.emoji, section.category.name))
            }
            items(section.items, key = { "item-${it.item.id}" }) { summary ->
                ItemRow(summary = summary, today = state.today, onClick = { onOpenItem(summary.item.id) })
            }
        }
        item(key = "fab-space") { Spacer(Modifier.height(88.dp)) }
    }
}

@Composable
private fun ItemRow(summary: ItemSummary, today: LocalDate, onClick: () -> Unit) {
    val last = summary.lastActivity
    ListItem(
        onClick = onClick,
        leadingContent = { EmojiAvatar(summary.emoji) },
        supportingContent = {
            Text(
                if (last == null) {
                    stringResource(R.string.item_no_entries)
                } else {
                    stringResource(R.string.format_two_parts, last.taskName, relativeDateText(last.date, today))
                },
            )
        },
        trailingContent = if (summary.item.archived) {
            { Text(stringResource(R.string.item_archived_label), style = MaterialTheme.typography.labelMedium) }
        } else {
            null
        },
    ) {
        Text(summary.item.name)
    }
}

@Composable
private fun EmptyItems(onAdd: () -> Unit, onUseTemplate: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.items_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.items_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(onClick = onAdd) {
            Text(stringResource(R.string.items_add))
        }
        OutlinedButton(onClick = onUseTemplate, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.action_use_template))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemsScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    val car = Category(id = 2, name = "Vehículos", emoji = "🚗")
    BitacoraTheme(dynamicColor = false) {
        ItemsScreen(
            state = ItemsUiState(
                loading = false,
                hasItems = true,
                categories = listOf(home, car),
                sections = listOf(
                    ItemSection(
                        home,
                        listOf(
                            ItemSummary(
                                Item(id = 1, categoryId = 1, name = "Filtro de ducha", emoji = "🚿"),
                                home,
                                LastActivity(1, 1, "Cambio de filtro", today.minusMonths(4)),
                            ),
                        ),
                    ),
                    ItemSection(car, listOf(ItemSummary(Item(id = 2, categoryId = 2, name = "Auto"), car, null))),
                ),
                today = today,
            ),
            onQueryChange = {},
            onCategoryFilterChange = {},
            onShowArchivedChange = {},
            onOpenItem = {},
            onNewItem = {},
            onOpenSettings = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemsScreenEmptyPreview() {
    BitacoraTheme(dynamicColor = false) {
        ItemsScreen(
            state = ItemsUiState(loading = false, today = LocalDate.of(2026, 11, 19)),
            onQueryChange = {},
            onCategoryFilterChange = {},
            onShowArchivedChange = {},
            onOpenItem = {},
            onNewItem = {},
            onOpenSettings = {},
        )
    }
}
