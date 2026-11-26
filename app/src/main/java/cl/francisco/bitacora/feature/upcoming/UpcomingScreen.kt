package cl.francisco.bitacora.feature.upcoming

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.LabeledFab
import cl.francisco.bitacora.core.ui.components.ReminderStatusChip
import cl.francisco.bitacora.core.ui.components.SettingsActionButton
import cl.francisco.bitacora.core.ui.dueTextOf
import cl.francisco.bitacora.core.ui.meterLeftTextOf
import cl.francisco.bitacora.core.ui.meterStaleTextOf
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.EffectiveDue
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.domain.schedule.UpcomingGroup
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.domain.schedule.UpcomingSection
import java.time.LocalDate

/** Navigation out of Upcoming. */
data class UpcomingNavigation(
    val onSearch: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onRecord: (itemId: Long, taskId: Long?) -> Unit = { _, _ -> },
    val onOpenItem: (itemId: Long) -> Unit = {},
    val onEditReminder: (itemId: Long, reminderId: Long) -> Unit = { _, _ -> },
    val onPickItemToRecord: () -> Unit = {},
    val onAddItem: () -> Unit = {},
    val onUseTemplate: () -> Unit = {},
    val onExportBackup: () -> Unit = {},
    val onOpenNotificationSettings: () -> Unit = {},
    val onUpdateMeter: (itemId: Long) -> Unit = {},
)

@Composable
fun UpcomingRoute(
    navigation: UpcomingNavigation,
    viewModel: UpcomingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshNotificationAccess()
        onPauseOrDispose {}
    }
    UpcomingScreen(
        state = state,
        navigation = navigation,
        onSelect = viewModel::onSelect,
        onToggleLater = viewModel::onToggleLater,
    )
    val selected = state.selected
    if (selected != null) {
        UpcomingOverlays(
            state = state,
            selected = selected,
            actions = UpcomingSheetActions(
                onDismiss = viewModel::onDismiss,
                onRecord = {
                    viewModel.onDismiss()
                    navigation.onRecord(selected.item.id, selected.reminder.taskId)
                },
                onOpenItem = {
                    viewModel.onDismiss()
                    navigation.onOpenItem(selected.item.id)
                },
                onEdit = {
                    viewModel.onDismiss()
                    navigation.onEditReminder(selected.item.id, selected.reminder.id)
                },
                onUpdateMeter = {
                    viewModel.onDismiss()
                    navigation.onUpdateMeter(selected.item.id)
                },
                onShowSnoozeOptions = viewModel::onShowSnoozeOptions,
                onSnooze = viewModel::onSnooze,
                onPickSnoozeDate = viewModel::onPickSnoozeDate,
                onSnoozeUntil = viewModel::onSnoozeUntil,
                onMarkDone = viewModel::onMarkDone,
                onRequestDelete = viewModel::onRequestDelete,
                onRequestStopReminding = viewModel::onRequestStopReminding,
                onConfirm = viewModel::onConfirm,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingScreen(
    state: UpcomingUiState,
    navigation: UpcomingNavigation,
    onSelect: (Long) -> Unit,
    onToggleLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_upcoming)) },
                actions = {
                    IconButton(onClick = navigation.onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.action_search))
                    }
                    SettingsActionButton(onClick = navigation.onOpenSettings)
                },
            )
        },
        floatingActionButton = {
            LabeledFab(
                text = stringResource(R.string.action_record),
                icon = Icons.Filled.Add,
                onClick = navigation.onPickItemToRecord,
            )
        },
    ) { innerPadding ->
        when {
            state.loading -> Unit
            state.sections.isEmpty() -> Column(modifier = Modifier.padding(innerPadding)) {
                if (state.notificationsBlocked) NotificationsOffNotice(navigation.onOpenNotificationSettings)
                state.backupNotice?.let { BackupNoticeCard(it, navigation.onExportBackup) }
                NothingPending(onAddItem = navigation.onAddItem, onUseTemplate = navigation.onUseTemplate)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding,
            ) {
                if (state.notificationsBlocked) {
                    item(key = "notifications-off") { NotificationsOffNotice(navigation.onOpenNotificationSettings) }
                }
                state.backupNotice?.let { notice ->
                    item(key = "backup") { BackupNoticeCard(notice, navigation.onExportBackup) }
                }
                state.sections.forEach { section ->
                    val collapsible = section.group == UpcomingGroup.LATER
                    val expanded = !collapsible || state.laterExpanded
                    item(key = "group-${section.group}") {
                        GroupHeader(section, collapsible, expanded, onToggle = onToggleLater)
                    }
                    if (expanded) {
                        items(section.reminders, key = { "reminder-${it.reminder.id}" }) { upcoming ->
                            UpcomingCard(upcoming, state.today, onClick = { onSelect(upcoming.reminder.id) })
                        }
                    }
                }
                item(key = "fab-space") { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@Composable
private fun GroupHeader(section: UpcomingSection, collapsible: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    val title = stringResource(R.string.format_group_count, stringResource(section.group.labelRes()), section.reminders.size)
    val stateText = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (collapsible) {
                    Modifier
                        .clickable(role = Role.Button, onClick = onToggle)
                        .semantics { stateDescription = stateText }
                } else {
                    Modifier
                },
            )
            .padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (collapsible) {
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
            )
        }
    }
}

internal fun UpcomingGroup.labelRes(): Int = when (this) {
    UpcomingGroup.OVERDUE -> R.string.group_overdue
    UpcomingGroup.TODAY -> R.string.group_today
    UpcomingGroup.NEXT_7_DAYS -> R.string.group_next_7_days
    UpcomingGroup.NEXT_30_DAYS -> R.string.group_next_30_days
    UpcomingGroup.LATER -> R.string.group_later
    UpcomingGroup.NO_ESTIMATE -> R.string.group_no_estimate
}

/** Emoji and item, task or title, when it is due, km if any and its status (section 9). */
@Composable
fun UpcomingCard(upcoming: UpcomingReminder, today: LocalDate, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            EmojiAvatar(upcoming.emoji)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = upcoming.item.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(text = upcoming.title, style = MaterialTheme.typography.titleMedium)
                upcoming.due.date?.let { date ->
                    Text(text = dueTextOf(date, upcoming.reminder.dueTime, today), style = MaterialTheme.typography.bodyMedium)
                }
                MeterLines(upcoming, today)
                upcoming.reminder.snoozedUntil?.takeIf { it.isAfter(today) }?.let { until ->
                    Text(
                        text = stringResource(R.string.upcoming_snoozed_until, BitacoraFormats.shortDate(until)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ReminderStatusChip(upcoming.status)
        }
    }
}

/** "faltan ~600 km" and, with an old reading, the request to update it (RF-18). */
@Composable
internal fun MeterLines(upcoming: UpcomingReminder, today: LocalDate) {
    val unit = upcoming.item.meterUnit
    meterLeftTextOf(upcoming.due, unit, today)?.let {
        Text(text = it, style = MaterialTheme.typography.bodyMedium)
    }
    if (upcoming.needsMeterUpdate(today)) {
        Text(
            text = meterStaleTextOf(upcoming.due.lastReading?.date, unit, today),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** Fixed notice at the top when notifications are off (section 9, RF-26). */
@Composable
private fun NotificationsOffNotice(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.upcoming_notifications_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.action_open_notification_settings)) }
        }
    }
}

/** RF-29: a discreet notice, not an error, with the way to export. */
@Composable
private fun BackupNoticeCard(notice: BackupNotice, onExport: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(if (notice == BackupNotice.NEVER) R.string.upcoming_backup_never else R.string.upcoming_backup_due),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onExport) { Text(stringResource(R.string.backup_export_action)) }
        }
    }
}

@Composable
private fun NothingPending(onAddItem: () -> Unit, onUseTemplate: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.upcoming_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.upcoming_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(onClick = onAddItem) { Text(stringResource(R.string.items_add)) }
        OutlinedButton(onClick = onUseTemplate, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.action_use_template))
        }
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun UpcomingScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    val shower = Item(id = 1, categoryId = 1, name = "Filtro de ducha", emoji = "🚿")
    val dentist = Item(id = 2, categoryId = 1, name = "Dentista", emoji = "🦷")
    val filterChange = Task(id = 1, itemId = 1, name = "Cambio de filtro", advanceDays = 7)
    val car = Item(id = 3, categoryId = 1, name = "Auto", emoji = "🚗", meterUnit = "km")
    val oilChange = Task(
        id = 2,
        itemId = 3,
        name = "Cambio de aceite",
        recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000),
        advanceDays = 14,
    )
    fun upcoming(id: Long, item: Item, task: Task?, title: String?, date: LocalDate, status: ReminderStatus) = UpcomingReminder(
        reminder = Reminder(
            id = id,
            itemId = item.id,
            taskId = task?.id,
            source = if (task != null) ReminderSource.AUTO else ReminderSource.MANUAL,
            title = title,
            dueDate = date,
            advanceDays = 7,
        ),
        item = item,
        category = home,
        task = task,
        due = EffectiveDue(date = date),
        status = status,
    )
    BitacoraTheme(dynamicColor = false) {
        UpcomingScreen(
            state = UpcomingUiState(
                loading = false,
                sections = listOf(
                    UpcomingSection(
                        UpcomingGroup.OVERDUE,
                        listOf(upcoming(1, shower, filterChange, null, today.minusDays(5), ReminderStatus.OVERDUE)),
                    ),
                    UpcomingSection(
                        UpcomingGroup.NEXT_30_DAYS,
                        listOf(upcoming(2, dentist, null, "Hora al dentista", today.plusDays(16), ReminderStatus.UP_TO_DATE)),
                    ),
                    UpcomingSection(
                        UpcomingGroup.LATER,
                        listOf(
                            upcoming(3, car, oilChange, null, today.plusDays(35), ReminderStatus.UP_TO_DATE).let {
                                it.copy(
                                    due = it.due.copy(
                                        dueMeter = 55_400,
                                        lastReading = MeterReading(itemId = 3, date = today.minusDays(40), value = 45_400),
                                    ),
                                )
                            },
                        ),
                    ),
                ),
                laterExpanded = true,
                today = today,
            ),
            navigation = UpcomingNavigation(),
            onSelect = {},
            onToggleLater = {},
        )
    }
}
