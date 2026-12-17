package cl.francisco.bitacora.feature.tasks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.AdvanceDaysPicker
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.SwitchRow
import cl.francisco.bitacora.core.ui.components.TimeIntervalFields
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.reminders.NoticePreview
import cl.francisco.bitacora.domain.usecase.TaskError

/** Callbacks of the task form, grouped to keep the screen signature readable. */
data class TaskFormActions(
    val onClose: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onByTimeChange: (Boolean) -> Unit = {},
    val onIntervalValueChange: (String) -> Unit = {},
    val onIntervalUnitChange: (IntervalUnit) -> Unit = {},
    val onByMeterChange: (Boolean) -> Unit = {},
    val onMeterIntervalChange: (String) -> Unit = {},
    val onAdvanceDaysChange: (Int) -> Unit = {},
    val onRemindersEnabledChange: (Boolean) -> Unit = {},
    val onRepeatOverdueChange: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDeleteRequest: () -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onDeleteDismiss: () -> Unit = {},
    val onMergeInto: (Long) -> Unit = {},
)

@Composable
fun TaskFormRoute(
    onClose: () -> Unit,
    viewModel: TaskFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onClose() }
    TaskFormScreen(
        state = state,
        actions = TaskFormActions(
            onClose = onClose,
            onNameChange = viewModel::onNameChange,
            onByTimeChange = viewModel::onByTimeChange,
            onIntervalValueChange = viewModel::onIntervalValueChange,
            onIntervalUnitChange = viewModel::onIntervalUnitChange,
            onByMeterChange = viewModel::onByMeterChange,
            onMeterIntervalChange = viewModel::onMeterIntervalChange,
            onAdvanceDaysChange = viewModel::onAdvanceDaysChange,
            onRemindersEnabledChange = viewModel::onRemindersEnabledChange,
            onRepeatOverdueChange = viewModel::onRepeatOverdueChange,
            onSave = viewModel::onSave,
            onDeleteRequest = viewModel::onDeleteRequest,
            onDeleteConfirm = viewModel::onDeleteConfirm,
            onDeleteDismiss = viewModel::onDeleteDismiss,
            onMergeInto = viewModel::onMergeInto,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskFormScreen(
    state: TaskFormUiState,
    actions: TaskFormActions,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else actions.onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.task_form_new_title else R.string.task_form_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    if (!state.isNew) {
                        IconButton(onClick = actions.onDeleteRequest) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
        bottomBar = { FormSaveBar(onSave = actions.onSave, enabled = !state.loading && !state.saving) },
    ) { innerPadding ->
        if (state.loading) return@Scaffold
        TaskFormContent(state, actions, Modifier.padding(innerPadding))
    }

    TaskDeleteDialogs(state, actions)

    if (confirmDiscard) {
        DiscardChangesDialog(
            onDiscard = {
                confirmDiscard = false
                actions.onClose()
            },
            onKeepEditing = { confirmDiscard = false },
        )
    }
}

@Composable
private fun TaskFormContent(state: TaskFormUiState, actions: TaskFormActions, modifier: Modifier = Modifier) {
    val fields = state.fields
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val nameError = when {
            TaskError.NAME_REQUIRED in state.errors -> stringResource(R.string.error_name_required)
            TaskError.DUPLICATE_NAME in state.errors -> stringResource(R.string.error_task_duplicate)
            else -> null
        }
        OutlinedTextField(
            value = fields.name,
            onValueChange = actions.onNameChange,
            label = { Text(stringResource(R.string.task_form_name)) },
            placeholder = { Text(stringResource(R.string.task_form_name_hint)) },
            isError = nameError != null,
            supportingText = nameError?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()
        Text(
            text = stringResource(R.string.task_form_repetition),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        SwitchRow(
            text = stringResource(R.string.task_form_repeat_by_time),
            checked = fields.byTime,
            onCheckedChange = actions.onByTimeChange,
        )
        if (fields.byTime) {
            TimeIntervalFields(
                value = fields.intervalValue,
                unit = fields.intervalUnit,
                onValueChange = actions.onIntervalValueChange,
                onUnitChange = actions.onIntervalUnitChange,
                isError = TaskError.INVALID_TIME_INTERVAL in state.errors,
            )
        }
        val meterUnit = state.meterUnit
        if (meterUnit != null) {
            SwitchRow(
                text = stringResource(R.string.task_form_repeat_by_meter, meterUnit),
                checked = fields.byMeter,
                onCheckedChange = actions.onByMeterChange,
            )
            if (fields.byMeter) {
                MeterIntervalField(fields.meterInterval, meterUnit, TaskError.INVALID_METER_INTERVAL in state.errors, actions)
            }
        }
        if (!fields.repeats) {
            Text(
                text = stringResource(R.string.task_form_no_repetition),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (fields.byTime && fields.byMeter) {
                Text(
                    text = stringResource(R.string.task_form_whichever_first),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
            NoticesSection(state, actions)
        }
    }
}

/** "Avisos": the switch, how early, what happens if it is missed and, last, when it will notify. */
@Composable
private fun NoticesSection(state: TaskFormUiState, actions: TaskFormActions) {
    val fields = state.fields
    Text(
        text = stringResource(R.string.task_form_notices),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    SwitchRow(
        text = stringResource(R.string.task_form_remind_me),
        supportingText = stringResource(R.string.task_form_remind_me_hint),
        checked = fields.remindersEnabled,
        onCheckedChange = actions.onRemindersEnabledChange,
    )
    if (fields.remindersEnabled) {
        AdvanceDaysPicker(selected = fields.advanceDays, onSelect = actions.onAdvanceDaysChange)
        val repeatDays = state.settingsOverdueRepeatDays
        SwitchRow(
            text = stringResource(R.string.task_form_repeat_overdue),
            supportingText = if (repeatDays > 0) {
                pluralStringResource(R.plurals.task_form_repeat_overdue_every, repeatDays, repeatDays)
            } else {
                stringResource(R.string.task_form_repeat_overdue_disabled)
            },
            checked = repeatDays > 0 && fields.repeatOverdue,
            onCheckedChange = actions.onRepeatOverdueChange,
            enabled = repeatDays > 0,
        )
    }
    state.preview?.let { NoticePreviewCard(it, state.meterUnit) }
}

@Composable
private fun NoticePreviewCard(preview: NoticePreview, meterUnit: String?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Notifications, contentDescription = null)
            Text(
                text = noticePreviewText(preview, meterUnit),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun MeterIntervalField(value: String, unit: String, isError: Boolean, actions: TaskFormActions) {
    OutlinedTextField(
        value = value,
        onValueChange = actions.onMeterIntervalChange,
        label = { Text(stringResource(R.string.repeat_every)) },
        suffix = { Text(unit) },
        isError = isError,
        supportingText = if (isError) {
            { Text(stringResource(R.string.error_meter_interval)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.width(200.dp),
    )
}

@Composable
private fun TaskDeleteDialogs(state: TaskFormUiState, actions: TaskFormActions) {
    val name = state.fields.name
    when (val dialog = state.deleteDialog) {
        null -> Unit
        TaskDeleteDialog.ConfirmDelete -> ConfirmDialog(
            title = stringResource(R.string.task_delete_title, name),
            text = stringResource(R.string.task_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = actions.onDeleteConfirm,
            onDismiss = actions.onDeleteDismiss,
        )
        is TaskDeleteDialog.CannotDelete -> AlertDialog(
            onDismissRequest = actions.onDeleteDismiss,
            title = { Text(stringResource(R.string.task_delete_title, name)) },
            text = { Text(pluralStringResource(R.plurals.task_cannot_delete, dialog.entryCount, dialog.entryCount)) },
            confirmButton = { TextButton(onClick = actions.onDeleteDismiss) { Text(stringResource(R.string.action_ok)) } },
        )
        is TaskDeleteDialog.Merge -> MergeDialog(name, dialog, actions.onMergeInto, actions.onDeleteDismiss)
    }
}

@Composable
private fun MergeDialog(
    taskName: String,
    dialog: TaskDeleteDialog.Merge,
    onMergeInto: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.task_delete_title, taskName)) },
        text = {
            Column {
                Text(pluralStringResource(R.plurals.task_merge_body, dialog.entryCount, dialog.entryCount))
                Column(modifier = Modifier.selectableGroup().padding(top = 8.dp)) {
                    dialog.targets.forEach { target ->
                        MergeTargetRow(target, selected == target.id) { selected = target.id }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { selected?.let(onMergeInto) }, enabled = selected != null) {
                Text(stringResource(R.string.task_merge_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun MergeTargetRow(task: Task, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(task.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun TaskFormScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        TaskFormScreen(
            state = TaskFormUiState(
                loading = false,
                isNew = false,
                meterUnit = "km",
                fields = TaskFormFields(
                    name = "Cambio de aceite",
                    byTime = true,
                    intervalValue = "6",
                    byMeter = true,
                    meterInterval = "10000",
                    advanceDays = 14,
                ),
                settingsOverdueRepeatDays = 7,
                preview = NoticePreview.Scheduled(
                    due = java.time.LocalDate.of(2027, 1, 10),
                    fromToday = false,
                    advanceDays = 14,
                    meterInterval = 10_000,
                    overdueRepeatDays = 7,
                    notifyTime = java.time.LocalTime.of(9, 0),
                    today = java.time.LocalDate.of(2026, 11, 19),
                ),
            ),
            actions = TaskFormActions(),
        )
    }
}
