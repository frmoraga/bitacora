package cl.francisco.bitacora.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.CategoryFilterChips
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.SearchField
import cl.francisco.bitacora.core.ui.components.SectionHeader
import cl.francisco.bitacora.core.ui.components.SettingsActionButton
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.HistoryEntry
import cl.francisco.bitacora.domain.model.HistoryMonth
import java.time.LocalDate
import java.time.YearMonth

/**
 * The history tab. [focusSearch] comes from the search button of Upcoming (section 9): the search
 * box takes the focus and [onSearchFocused] clears the request.
 */
@Composable
fun HistoryRoute(
    onOpenSettings: () -> Unit,
    onOpenEntry: (entryId: Long) -> Unit,
    focusSearch: Boolean = false,
    onSearchFocused: () -> Unit = {},
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onCategoryFilterChange = viewModel::onCategoryFilterChange,
        onItemFilterChange = viewModel::onItemFilterChange,
        onOpenEntry = onOpenEntry,
        onOpenSettings = onOpenSettings,
        focusSearch = focusSearch,
        onSearchFocused = onSearchFocused,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onQueryChange: (String) -> Unit,
    onCategoryFilterChange: (Long?) -> Unit,
    onItemFilterChange: (Long?) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    focusSearch: Boolean = false,
    onSearchFocused: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_history)) },
                actions = { SettingsActionButton(onClick = onOpenSettings) },
            )
        },
    ) { innerPadding ->
        if (state.loading) return@Scaffold
        HistoryList(
            state = state,
            contentPadding = innerPadding,
            onQueryChange = onQueryChange,
            onCategoryFilterChange = onCategoryFilterChange,
            onItemFilterChange = onItemFilterChange,
            onOpenEntry = onOpenEntry,
            focusSearch = focusSearch,
            onSearchFocused = onSearchFocused,
        )
    }
}

@Composable
private fun HistoryList(
    state: HistoryUiState,
    contentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onCategoryFilterChange: (Long?) -> Unit,
    onItemFilterChange: (Long?) -> Unit,
    onOpenEntry: (Long) -> Unit,
    focusSearch: Boolean,
    onSearchFocused: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            focusRequester.requestFocus()
            onSearchFocused()
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "search") {
            SearchField(
                query = state.query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.history_search_hint),
                modifier = Modifier.focusRequester(focusRequester),
            )
        }
        item(key = "categories") {
            CategoryFilterChips(categories = state.categories, selected = state.categoryFilter, onSelect = onCategoryFilterChange)
        }
        if (state.items.size > 1) {
            item(key = "items") { ItemChips(state, onItemFilterChange) }
        }
        if (state.months.isEmpty()) {
            item(key = "empty") { EmptyHistory(state) }
        }
        state.months.forEach { month ->
            item(key = "month-${month.month}") { SectionHeader(BitacoraFormats.monthYear(month.month)) }
            items(month.entries, key = { "entry-${it.entry.id}" }) { row ->
                HistoryRow(row, onClick = { onOpenEntry(row.entry.id) })
            }
        }
    }
}

@Composable
private fun ItemChips(state: HistoryUiState, onItemFilterChange: (Long?) -> Unit) {
    LazyRow(
        modifier = Modifier.padding(top = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.items, key = { it.itemId }) { item ->
            val selected = state.itemFilter == item.itemId
            FilterChip(
                selected = selected,
                onClick = { onItemFilterChange(if (selected) null else item.itemId) },
                label = { Text(stringResource(R.string.format_emoji_name, item.emoji, item.name)) },
            )
        }
    }
}

/** Date and item, task, first line of the detail and a clip when it has attachments (section 9). */
@Composable
private fun HistoryRow(row: HistoryEntry, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { EmojiAvatar(row.emoji) },
        overlineContent = {
            Text(
                text = stringResource(R.string.format_two_parts, BitacoraFormats.shortDate(row.entry.date), row.itemName),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = row.summary?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        trailingContent = if (row.hasAttachments) {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_attach_file),
                    contentDescription = stringResource(R.string.history_has_attachments),
                )
            }
        } else {
            null
        },
    ) {
        Text(row.taskName)
    }
}

@Composable
private fun EmptyHistory(state: HistoryUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            state.query.isNotBlank() -> EmptyText(stringResource(R.string.items_no_results, state.query.trim()))
            state.isFiltered -> EmptyText(stringResource(R.string.history_none_in_view))
            else -> {
                Text(
                    text = stringResource(R.string.history_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                EmptyText(stringResource(R.string.history_empty_body), Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun EmptyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun HistoryScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    fun row(id: Long, item: String, emoji: String, task: String, date: LocalDate, detail: String?, attachments: Int = 0) = HistoryEntry(
        entry = Entry(id = id, itemId = id, taskId = id, date = date, description = detail),
        itemName = item,
        emoji = emoji,
        categoryId = 1,
        taskName = task,
        attachmentCount = attachments,
    )
    BitacoraTheme(dynamicColor = false) {
        HistoryScreen(
            state = HistoryUiState(
                loading = false,
                categories = listOf(Category(id = 1, name = "Hogar", emoji = "🏠"), Category(id = 2, name = "Salud", emoji = "🩺")),
                months = listOf(
                    HistoryMonth(
                        YearMonth.of(2026, 11),
                        listOf(
                            row(1, "Auto", "🚗", "Cambio de aceite y filtro", today, "Aceite 5W-30, filtro original", attachments = 2),
                            row(2, "Filtro de ducha", "🚿", "Cambio de filtro", today.minusDays(5), null),
                        ),
                    ),
                    HistoryMonth(YearMonth.of(2026, 10), listOf(row(3, "Dentista", "🦷", "Control", today.minusMonths(1), "Limpieza"))),
                ),
            ),
            onQueryChange = {},
            onCategoryFilterChange = {},
            onItemFilterChange = {},
            onOpenEntry = {},
            onOpenSettings = {},
        )
    }
}
