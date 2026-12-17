package cl.francisco.bitacora.feature.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.CenteredMessage
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.LabeledFab
import cl.francisco.bitacora.core.ui.components.ReminderStatusChip
import cl.francisco.bitacora.core.ui.components.SectionHeader
import cl.francisco.bitacora.core.ui.clpText
import cl.francisco.bitacora.core.ui.dueTextOf
import cl.francisco.bitacora.core.ui.meterFieldLabelOf
import cl.francisco.bitacora.core.ui.meterLeftTextOf
import cl.francisco.bitacora.core.ui.meterStaleTextOf
import cl.francisco.bitacora.core.ui.meterSummaryTextOf
import cl.francisco.bitacora.core.ui.meterTextOf
import cl.francisco.bitacora.core.ui.meterUpdateLabelOf
import cl.francisco.bitacora.core.ui.relativeDateText
import cl.francisco.bitacora.core.ui.taskScheduleTextOf
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemDeletionSummary
import cl.francisco.bitacora.domain.model.ItemDetail
import cl.francisco.bitacora.domain.model.ItemSpending
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TaskSummary
import cl.francisco.bitacora.domain.schedule.MeterSummary
import java.time.LocalDate

@Composable
fun ItemDetailRoute(
    onBack: () -> Unit,
    onEditItem: (itemId: Long) -> Unit,
    onNewTask: (itemId: Long) -> Unit,
    onEditTask: (itemId: Long, taskId: Long) -> Unit,
    onRecord: (itemId: Long, taskId: Long?) -> Unit,
    onOpenEntry: (entryId: Long) -> Unit,
    onNewReminder: (itemId: Long) -> Unit,
    onEditReminder: (itemId: Long, reminderId: Long) -> Unit,
    onUpdateMeter: (itemId: Long) -> Unit,
    viewModel: ItemDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.closed) { if (state.closed) onBack() }
    val snackbar = remember { SnackbarHostState() }
    val quickEntry = state.quickEntry
    val savedText = quickEntry?.let { stringResource(R.string.task_done_today_saved, it.taskName) }
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(quickEntry) {
        if (quickEntry == null || savedText == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(savedText, actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.onUndoQuickEntry(quickEntry.entryId)
        } else {
            viewModel.onQuickEntryShown()
        }
    }
    ItemDetailScreen(
        state = state,
        onBack = onBack,
        onEditItem = onEditItem,
        onNewTask = onNewTask,
        onEditTask = onEditTask,
        onRecord = onRecord,
        onOpenEntry = onOpenEntry,
        onNewReminder = onNewReminder,
        onEditReminder = onEditReminder,
        onHistoryFilterChange = viewModel::onHistoryFilterChange,
        onArchivedChange = viewModel::onArchivedChange,
        onDeleteRequest = viewModel::onDeleteRequest,
        onDeleteConfirm = viewModel::onDeleteConfirm,
        onDeleteDismiss = viewModel::onDeleteDismiss,
        onDoneToday = viewModel::onDoneToday,
        snackbarHostState = snackbar,
        meterActions = MeterActions(
            onUpdate = onUpdateMeter,
            onDeleteReadingRequest = viewModel::onDeleteReadingRequest,
            onDeleteReadingConfirm = viewModel::onDeleteReadingConfirm,
            onDeleteReadingDismiss = viewModel::onDeleteReadingDismiss,
        ),
    )
}

/** Callbacks of the meter card and its readings (RF-16, RF-17). */
data class MeterActions(
    val onUpdate: (itemId: Long) -> Unit = {},
    val onDeleteReadingRequest: (MeterReading) -> Unit = {},
    val onDeleteReadingConfirm: () -> Unit = {},
    val onDeleteReadingDismiss: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailScreen(
    state: ItemDetailUiState,
    onBack: () -> Unit,
    onEditItem: (Long) -> Unit,
    onNewTask: (Long) -> Unit,
    onEditTask: (Long, Long) -> Unit,
    onRecord: (Long, Long?) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onHistoryFilterChange: (Long?) -> Unit,
    onArchivedChange: (Boolean) -> Unit,
    onDeleteRequest: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onNewReminder: (Long) -> Unit = {},
    onEditReminder: (Long, Long) -> Unit = { _, _ -> },
    meterActions: MeterActions = MeterActions(),
    onDoneToday: (taskId: Long) -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val detail = state.detail
    var showReadings by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (detail != null) Text(detail.item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (detail != null) {
                        IconButton(onClick = { onEditItem(detail.item.id) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        ItemMenu(
                            archived = detail.item.archived,
                            onNewTask = { onNewTask(detail.item.id) },
                            onNewReminder = { onNewReminder(detail.item.id) },
                            onArchivedChange = onArchivedChange,
                            onDelete = onDeleteRequest,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (detail != null) {
                LabeledFab(
                    text = stringResource(R.string.action_record),
                    icon = Icons.Filled.Add,
                    onClick = { onRecord(detail.item.id, null) },
                )
            }
        },
    ) { innerPadding ->
        when {
            state.loading -> Unit
            detail == null -> CenteredMessage(
                text = stringResource(R.string.item_not_found),
                modifier = Modifier.padding(innerPadding),
            )
            else -> ItemDetailContent(
                state = state,
                detail = detail,
                contentPadding = innerPadding,
                onEditTask = { taskId -> onEditTask(detail.item.id, taskId) },
                onRecord = { taskId -> onRecord(detail.item.id, taskId) },
                onDoneToday = onDoneToday,
                onOpenEntry = onOpenEntry,
                onHistoryFilterChange = onHistoryFilterChange,
                onEditReminder = { reminderId -> onEditReminder(detail.item.id, reminderId) },
                onUpdateMeter = { meterActions.onUpdate(detail.item.id) },
                onShowReadings = { showReadings = true },
            )
        }
    }

    val meter = detail?.meter
    if (showReadings && meter != null) {
        ReadingsSheet(
            detail = detail,
            meter = meter,
            onOpenEntry = { entryId ->
                showReadings = false
                onOpenEntry(entryId)
            },
            onDeleteRequest = meterActions.onDeleteReadingRequest,
            onDismiss = { showReadings = false },
        )
    }
    state.readingToDelete?.let { reading ->
        ConfirmDialog(
            title = stringResource(
                R.string.meter_reading_delete_title,
                meterTextOf(reading.value, detail?.item?.meterUnit),
                BitacoraFormats.shortDate(reading.date),
            ),
            text = stringResource(R.string.cannot_undo),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = meterActions.onDeleteReadingConfirm,
            onDismiss = meterActions.onDeleteReadingDismiss,
        )
    }

    val deletion = state.deletion
    if (deletion != null && detail != null) {
        DeleteItemDialog(
            itemName = detail.item.name,
            summary = deletion,
            onConfirm = onDeleteConfirm,
            onDismiss = onDeleteDismiss,
        )
    }
}

@Composable
private fun ItemMenu(
    archived: Boolean,
    onNewTask: () -> Unit,
    onNewReminder: () -> Unit,
    onArchivedChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.item_new_task)) },
            onClick = {
                expanded = false
                onNewTask()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.item_new_reminder)) },
            onClick = {
                expanded = false
                onNewReminder()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(if (archived) R.string.item_unarchive else R.string.item_archive)) },
            onClick = {
                expanded = false
                onArchivedChange(!archived)
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete)) },
            onClick = {
                expanded = false
                onDelete()
            },
        )
    }
}

@Composable
private fun ItemDetailContent(
    state: ItemDetailUiState,
    detail: ItemDetail,
    contentPadding: PaddingValues,
    onEditTask: (Long) -> Unit,
    onRecord: (Long) -> Unit,
    onDoneToday: (Long) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onHistoryFilterChange: (Long?) -> Unit,
    onEditReminder: (Long) -> Unit,
    onUpdateMeter: () -> Unit,
    onShowReadings: () -> Unit,
) {
    var otherTasksExpanded by rememberSaveable { mutableStateOf(false) }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "header") { ItemHeader(detail.item, detail.category, detail.emoji) }
        detail.meter?.let { meter ->
            item(key = "meter") { MeterCard(meter, state.today, onUpdateMeter, onShowReadings) }
        }
        detail.spending?.let { spending ->
            item(key = "spending") { SpendingRow(spending) }
        }
        if (detail.item.archived) {
            item(key = "archived") { ArchivedBanner() }
        }

        tasksSection(
            detail = detail,
            today = state.today,
            otherTasksExpanded = otherTasksExpanded,
            onToggleOtherTasks = { otherTasksExpanded = !otherTasksExpanded },
            onEditTask = onEditTask,
            onRecord = onRecord,
            onDoneToday = onDoneToday,
        )

        if (detail.manualReminders.isNotEmpty()) {
            item(key = "reminders-header") { SectionHeader(stringResource(R.string.item_manual_reminders)) }
            items(detail.manualReminders, key = { "reminder-${it.reminder.id}" }) { upcoming ->
                ManualReminderRow(upcoming, state.today, onClick = { onEditReminder(upcoming.reminder.id) })
            }
        }

        item(key = "history-header") { SectionHeader(stringResource(R.string.item_history)) }
        if (state.historyTasks.size > 1) {
            item(key = "history-chips") {
                HistoryChips(tasks = state.historyTasks, selected = state.historyFilter, onSelect = onHistoryFilterChange)
            }
        }
        if (state.history.isEmpty()) {
            item(key = "history-empty") {
                Text(
                    text = stringResource(R.string.item_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        items(state.history, key = { "entry-${it.entry.id}" }) { row ->
            HistoryEntryRow(row = row, today = state.today, onClick = { onOpenEntry(row.entry.id) })
        }
        item(key = "fab-space") { Spacer(Modifier.height(88.dp)) }
    }
}

private fun LazyListScope.tasksSection(
    detail: ItemDetail,
    today: LocalDate,
    otherTasksExpanded: Boolean,
    onToggleOtherTasks: () -> Unit,
    onEditTask: (Long) -> Unit,
    onRecord: (Long) -> Unit,
    onDoneToday: (Long) -> Unit,
) {
    if (detail.tasks.isEmpty()) {
        item(key = "tasks-empty") {
            Text(
                text = stringResource(R.string.item_tasks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }
    if (detail.repeatingTasks.isNotEmpty()) {
        item(key = "repeating-header") { SectionHeader(stringResource(R.string.item_repeating_tasks)) }
        // Until the first entry, a line says how it works (phase 12).
        if (detail.entries.isEmpty()) item(key = "how-it-works") { HowItWorksHint() }
        items(detail.repeatingTasks, key = { "task-${it.task.id}" }) { summary ->
            RepeatingTaskCard(
                summary = summary,
                item = detail.item,
                today = today,
                onEdit = { onEditTask(summary.task.id) },
                onDoneToday = { onDoneToday(summary.task.id) },
                onRecord = { onRecord(summary.task.id) },
            )
        }
    }
    val others = detail.otherTasks
    if (others.isNotEmpty()) {
        item(key = "others-header") {
            OtherTasksHeader(count = others.size, expanded = otherTasksExpanded, onToggle = onToggleOtherTasks)
        }
        if (otherTasksExpanded) {
            items(others, key = { "task-${it.task.id}" }) { summary ->
                TaskRow(summary, today, onEdit = { onEditTask(summary.task.id) }, onRecord = { onRecord(summary.task.id) })
            }
        }
    }
}

@Composable
private fun ItemHeader(item: Item, category: Category, emoji: String) {
    Column(modifier = Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiAvatar(emoji = emoji, size = 56.dp)
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.format_emoji_name, category.emoji, category.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item.notes?.let { notes ->
            Text(
                text = notes,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** "45.400 km · actualizado hace 12 días · ~30 km/día" and "Actualizar km" (RF-16 to RF-18). */
@Composable
private fun MeterCard(meter: MeterSummary, today: LocalDate, onUpdate: () -> Unit, onShowReadings: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                text = meterFieldLabelOf(meter.unit),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = meterSummaryTextOf(meter, today),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (meter.needsUpdate) {
                Text(
                    text = meterStaleTextOf(meter.last?.date, meter.unit, today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = onUpdate) { Text(meterUpdateLabelOf(meter.unit)) }
                if (meter.readings.isNotEmpty()) {
                    TextButton(onClick = onShowReadings) { Text(stringResource(R.string.meter_readings)) }
                }
            }
        }
    }
}

/**
 * Every reading, newest first. Readings of an entry open it (they change from there); readings
 * taken with "Actualizar km" can be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadingsSheet(
    detail: ItemDetail,
    meter: MeterSummary,
    onOpenEntry: (Long) -> Unit,
    onDeleteRequest: (MeterReading) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.meter_readings),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .semantics { heading() },
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(meter.readings, key = { it.id }) { reading ->
                val value = meterTextOf(reading.value, meter.unit)
                val source = detail.readingTaskName(reading) ?: stringResource(R.string.meter_reading_manual)
                val supporting = stringResource(R.string.format_two_parts, BitacoraFormats.shortDate(reading.date), source)
                val entryId = reading.entryId
                if (entryId != null) {
                    ListItem(onClick = { onOpenEntry(entryId) }, supportingContent = { Text(supporting) }) { Text(value) }
                } else {
                    ListItem(
                        supportingContent = { Text(supporting) },
                        trailingContent = {
                            IconButton(onClick = { onDeleteRequest(reading) }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.meter_reading_delete))
                            }
                        },
                    ) { Text(value) }
                }
            }
        }
    }
}

/** "Este año $87.000 · Total $312.000" (RF-23). */
@Composable
private fun SpendingRow(spending: ItemSpending) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.spending_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.spending_value, clpText(spending.thisYear), clpText(spending.total)),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun ArchivedBanner() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Text(
            text = stringResource(R.string.item_archived_banner),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun OtherTasksHeader(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val stateText = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = stateText }
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = pluralStringResource(R.plurals.item_other_tasks, count, count),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
        )
    }
}

@Composable
private fun TaskRow(summary: TaskSummary, today: LocalDate, onEdit: () -> Unit, onRecord: () -> Unit) {
    val last = summary.lastEntry
    ListItem(
        onClick = onEdit,
        supportingContent = {
            Text(
                if (last == null) {
                    stringResource(R.string.task_no_entries)
                } else {
                    stringResource(R.string.task_last_entry, relativeDateText(last.date, today))
                },
            )
        },
        trailingContent = {
            TextButton(onClick = onRecord) { Text(stringResource(R.string.action_record)) }
        },
    ) {
        Text(summary.task.name)
    }
}

/** "Anota cada vez que lo hagas y te aviso cuando toque de nuevo", while the item has no entries. */
@Composable
private fun HowItWorksHint() {
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = stringResource(R.string.item_detail_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * A repeating task (section 9): name with its edit button, repetition and notice, last time, next
 * date and status, "Lo hice hoy" (RF-34) and "Registrar…" (the full form).
 */
@Composable
private fun RepeatingTaskCard(
    summary: TaskSummary,
    item: Item,
    today: LocalDate,
    onEdit: () -> Unit,
    onDoneToday: () -> Unit,
    onRecord: () -> Unit,
) {
    val task = summary.task
    val last = summary.lastEntry
    val reminder = summary.autoReminder
    val meterUnit = item.meterUnit
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp)) {
            Text(text = task.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.task_edit_named, task.name))
            }
        }
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            taskScheduleTextOf(task.recurrence, meterUnit, task.advanceDays, task.remindersEnabled)?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = if (last == null) {
                    // RF-15: no entries, no reminder.
                    stringResource(R.string.task_no_entries_repeating)
                } else {
                    stringResource(R.string.task_last_entry, relativeDateText(last.date, today))
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (task.remindersEnabled && reminder != null) {
                reminder.due.date?.let { due ->
                    Text(stringResource(R.string.task_next_due, dueTextOf(due, null, today)), style = MaterialTheme.typography.bodyMedium)
                }
                meterLeftTextOf(reminder.due, meterUnit, today)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                ReminderStatusChip(reminder.status)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                // By meter the entry needs a reading: only the full form (SPEC §16).
                if (!(item.hasMeter && task.recurrence.meter != null)) {
                    val doneToday = last?.date == today
                    val doneLabel = stringResource(R.string.task_done_today_named, task.name)
                    FilledTonalButton(
                        onClick = onDoneToday,
                        enabled = !doneToday,
                        modifier = Modifier.semantics { if (!doneToday) contentDescription = doneLabel },
                    ) {
                        if (doneToday) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(stringResource(if (doneToday) R.string.task_done_today_already else R.string.task_done_today))
                    }
                }
                OutlinedButton(onClick = onRecord) { Text(stringResource(R.string.task_record_details)) }
            }
        }
    }
}

@Composable
private fun ManualReminderRow(upcoming: UpcomingReminder, today: LocalDate, onClick: () -> Unit) {
    val reminder = upcoming.reminder
    ListItem(
        onClick = onClick,
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                reminder.dueDate?.let { Text(dueTextOf(it, reminder.dueTime, today)) }
                ReminderStatusChip(upcoming.status)
            }
        },
    ) {
        Text(upcoming.title)
    }
}

@Composable
private fun HistoryChips(tasks: List<Task>, selected: Long?, onSelect: (Long?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.filter_all)) },
            )
        }
        items(tasks, key = { it.id }) { task ->
            val isSelected = selected == task.id
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(if (isSelected) null else task.id) },
                label = { Text(task.name) },
            )
        }
    }
}

@Composable
private fun HistoryEntryRow(row: HistoryRow, today: LocalDate, onClick: () -> Unit) {
    val entry = row.entry
    val summary = (entry.description ?: entry.outcome)?.lineSequence()?.firstOrNull()
    ListItem(
        onClick = onClick,
        overlineContent = {
            Text(
                stringResource(
                    R.string.format_two_parts,
                    BitacoraFormats.shortDate(entry.date),
                    relativeDateText(entry.date, today),
                ),
            )
        },
        supportingContent = summary?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    ) {
        Text(row.taskName)
    }
}

@Composable
private fun DeleteItemDialog(
    itemName: String,
    summary: ItemDeletionSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val body = buildList {
        add(
            if (summary.entries == 0) {
                stringResource(R.string.item_delete_no_entries)
            } else {
                pluralStringResource(R.plurals.item_delete_entries, summary.entries, summary.entries)
            },
        )
        if (summary.attachments > 0) {
            add(pluralStringResource(R.plurals.item_delete_attachments, summary.attachments, summary.attachments))
        }
        add(stringResource(R.string.cannot_undo))
    }.joinToString(" ")
    ConfirmDialog(
        title = stringResource(R.string.item_delete_title, itemName),
        text = body,
        confirmLabel = stringResource(R.string.action_delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun ItemDetailScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    val category = Category(id = 1, name = "Hogar", emoji = "🏠")
    val item = Item(id = 1, categoryId = 1, name = "Filtro de ducha", emoji = "🚿", notes = "Ducha del baño principal")
    val task = Task(id = 1, itemId = 1, name = "Cambio de filtro", advanceDays = 7)
    val entries = listOf(
        Entry(id = 2, itemId = 1, taskId = 1, date = today.minusMonths(4), description = "Marca Aqua, repuesto original"),
        Entry(id = 1, itemId = 1, taskId = 1, date = today.minusMonths(10)),
    )
    val detail = ItemDetail(item, category, listOf(TaskSummary(task, 2, entries.first())), entries)
    BitacoraTheme(dynamicColor = false) {
        ItemDetailScreen(
            state = ItemDetailUiState(
                loading = false,
                detail = detail,
                historyTasks = listOf(task),
                history = entries.map { HistoryRow(it, task.name) },
                today = today,
            ),
            onBack = {},
            onEditItem = {},
            onNewTask = {},
            onEditTask = { _, _ -> },
            onRecord = { _, _ -> },
            onOpenEntry = {},
            onHistoryFilterChange = {},
            onArchivedChange = {},
            onDeleteRequest = {},
            onDeleteConfirm = {},
            onDeleteDismiss = {},
        )
    }
}
