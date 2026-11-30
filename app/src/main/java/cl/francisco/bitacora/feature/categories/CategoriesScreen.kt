package cl.francisco.bitacora.feature.categories

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.LabeledFab
import cl.francisco.bitacora.core.ui.components.SectionHeader
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.CategorySuggestion

@Composable
fun CategoriesRoute(
    onBack: () -> Unit,
    onEdit: (categoryId: Long) -> Unit,
    onNew: () -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CategoriesScreen(
        state = state,
        onBack = onBack,
        onEdit = onEdit,
        onNew = onNew,
        onMove = viewModel::onMove,
        onAddSuggestion = viewModel::onAddSuggestion,
    )
}

/**
 * Categories in their order (RF-31). Buttons move them up and down: easier than dragging and
 * reachable with TalkBack. Below, the suggested ones the user does not have (SPEC §13).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    state: CategoriesUiState,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onNew: () -> Unit,
    onMove: (categoryId: Long, up: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onAddSuggestion: (CategorySuggestion) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.categories_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        floatingActionButton = {
            LabeledFab(text = stringResource(R.string.categories_new), icon = Icons.Filled.Add, onClick = onNew)
        },
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
            itemsIndexed(state.rows, key = { _, row -> row.category.id }) { index, row ->
                CategoryRowItem(
                    row = row,
                    canMoveUp = index > 0,
                    canMoveDown = index < state.rows.lastIndex,
                    onEdit = { onEdit(row.category.id) },
                    onMove = { up -> onMove(row.category.id, up) },
                )
            }
            if (state.suggestions.isNotEmpty()) {
                item(key = "suggested-header") {
                    SectionHeader(stringResource(R.string.categories_suggested))
                    Text(
                        text = stringResource(R.string.categories_suggested_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                items(state.suggestions, key = { "suggested-${it.name}" }) { suggestion ->
                    SuggestionRow(suggestion, onAdd = { onAddSuggestion(suggestion) })
                }
            }
            item(key = "fab-space") { Spacer(Modifier.height(88.dp)) }
        }
    }
}

@Composable
private fun CategoryRowItem(row: CategoryRow, canMoveUp: Boolean, canMoveDown: Boolean, onEdit: () -> Unit, onMove: (Boolean) -> Unit) {
    val category = row.category
    val items = if (row.items == 0) {
        stringResource(R.string.category_no_items)
    } else {
        pluralStringResource(R.plurals.category_items, row.items, row.items)
    }
    ListItem(
        onClick = onEdit,
        leadingContent = { EmojiAvatar(category.emoji) },
        supportingContent = {
            Text(
                if (category.isSensitive) {
                    stringResource(R.string.format_two_parts, items, stringResource(R.string.category_sensitive_label))
                } else {
                    items
                },
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = { onMove(true) }, enabled = canMoveUp) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.category_move_up, category.name))
                }
                IconButton(onClick = { onMove(false) }, enabled = canMoveDown) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.category_move_down, category.name))
                }
            }
        },
    ) {
        Text(category.name)
    }
}

/** A suggested category: tapping the row adds it. */
@Composable
private fun SuggestionRow(suggestion: CategorySuggestion, onAdd: () -> Unit) {
    ListItem(
        onClick = onAdd,
        leadingContent = { EmojiAvatar(suggestion.emoji) },
        supportingContent = if (suggestion.isSensitive) {
            { Text(stringResource(R.string.category_sensitive_label)) }
        } else {
            null
        },
        trailingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
    ) {
        Text(suggestion.name)
    }
}

@Preview(showBackground = true)
@Composable
private fun CategoriesScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        CategoriesScreen(
            state = CategoriesUiState(
                loading = false,
                rows = listOf(
                    CategoryRow(Category(id = 1, name = "Hogar", emoji = "🏠"), 3),
                    CategoryRow(Category(id = 2, name = "Salud", emoji = "🩺", isSensitive = true), 2),
                    CategoryRow(Category(id = 3, name = "Otros", emoji = "📦"), 0),
                ),
                suggestions = listOf(CategorySuggestion("Jardín y plantas", "🌱"), CategorySuggestion("Deporte", "🏃")),
            ),
            onBack = {},
            onEdit = {},
            onNew = {},
            onMove = { _, _ -> },
        )
    }
}
