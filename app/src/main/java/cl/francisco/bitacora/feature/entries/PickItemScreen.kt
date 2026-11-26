package cl.francisco.bitacora.feature.entries

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.relativeDateText
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemSummary
import cl.francisco.bitacora.domain.model.LastActivity
import java.time.LocalDate

@Composable
fun PickItemRoute(
    onBack: () -> Unit,
    onPick: (itemId: Long) -> Unit,
    onAddItem: () -> Unit,
    viewModel: PickItemViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PickItemScreen(state, onBack, viewModel::onQueryChange, onPick, onAddItem)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickItemScreen(
    state: PickItemUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onPick: (Long) -> Unit,
    onAddItem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pick_item_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        when {
            state.loading -> Unit
            !state.hasItems -> Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.items_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Button(onClick = onAddItem) { Text(stringResource(R.string.items_add)) }
            }
            else -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
                item(key = "search") {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        placeholder = { Text(stringResource(R.string.items_search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                    )
                }
                items(state.items, key = { it.item.id }) { summary ->
                    PickItemRow(summary, state.today, onClick = { onPick(summary.item.id) })
                }
                if (state.items.isEmpty()) {
                    item(key = "no-results") {
                        Text(
                            text = stringResource(R.string.items_no_results, state.query.trim()),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickItemRow(summary: ItemSummary, today: LocalDate, onClick: () -> Unit) {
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
    ) {
        Text(summary.item.name)
    }
}

@Preview(showBackground = true)
@Composable
private fun PickItemScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    BitacoraTheme(dynamicColor = false) {
        PickItemScreen(
            state = PickItemUiState(
                loading = false,
                hasItems = true,
                items = listOf(
                    ItemSummary(
                        Item(id = 1, categoryId = 1, name = "Filtro de ducha", emoji = "🚿"),
                        home,
                        LastActivity(1, 1, "Cambio de filtro", today.minusMonths(4)),
                    ),
                ),
                today = today,
            ),
            onBack = {},
            onQueryChange = {},
            onPick = {},
            onAddItem = {},
        )
    }
}
