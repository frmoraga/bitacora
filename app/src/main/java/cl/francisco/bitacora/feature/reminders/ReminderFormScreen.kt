package cl.francisco.bitacora.feature.reminders

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.AdvanceDaysPicker
import cl.francisco.bitacora.core.ui.components.AdvanceMinutesPicker
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.DateBounds
import cl.francisco.bitacora.core.ui.components.DatePickerField
import cl.francisco.bitacora.core.ui.components.DateShortcutChips
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.OptionalTimeField
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.usecase.ReminderError
import java.time.LocalDate
import java.time.LocalTime

data class ReminderFormActions(
    val onClose: () -> Unit = {},
    val onTitleChange: (String) -> Unit = {},
    val onTaskChange: (Long?) -> Unit = {},
    val onDateChange: (LocalDate) -> Unit = {},
    val onTimeChange: (LocalTime?) -> Unit = {},
    val onAdvanceDaysChange: (Int) -> Unit = {},
    val onAdvanceMinutesChange: (Int) -> Unit = {},
    val onNoteChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMarkDone: () -> Unit = {},
    val onDeleteRequest: () -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onDeleteDismiss: () -> Unit = {},
)

@Composable
fun ReminderFormRoute(
    onClose: () -> Unit,
    viewModel: ReminderFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onClose() }
    ReminderFormScreen(
        state = state,
        actions = ReminderFormActions(
            onClose = onClose,
            onTitleChange = viewModel::onTitleChange,
            onTaskChange = viewModel::onTaskChange,
            onDateChange = viewModel::onDateChange,
            onTimeChange = viewModel::onTimeChange,
            onAdvanceDaysChange = viewModel::onAdvanceDaysChange,
            onAdvanceMinutesChange = viewModel::onAdvanceMinutesChange,
            onNoteChange = viewModel::onNoteChange,
            onSave = viewModel::onSave,
            onMarkDone = viewModel::onMarkDone,
            onDeleteRequest = viewModel::onDeleteRequest,
            onDeleteConfirm = viewModel::onDeleteConfirm,
            onDeleteDismiss = viewModel::onDeleteDismiss,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderFormScreen(
    state: ReminderFormUiState,
    actions: ReminderFormActions,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else actions.onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(if (state.isNew) R.string.reminder_form_new_title else R.string.reminder_form_edit_title))
                        if (state.itemName.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.format_emoji_name, state.itemEmoji, state.itemName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    if (!state.isNew) {
                        IconButton(onClick = actions.onMarkDone) {
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_mark_done))
                        }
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
        ReminderFormContent(state, actions, Modifier.padding(innerPadding))
    }

    if (state.confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.reminder_delete_title),
            text = stringResource(R.string.cannot_undo),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = actions.onDeleteConfirm,
            onDismiss = actions.onDeleteDismiss,
        )
    }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderFormContent(state: ReminderFormUiState, actions: ReminderFormActions, modifier: Modifier = Modifier) {
    val fields = state.fields
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val titleError = ReminderError.TITLE_REQUIRED in state.errors
        OutlinedTextField(
            value = fields.title,
            onValueChange = actions.onTitleChange,
            label = { Text(stringResource(R.string.reminder_field_title)) },
            placeholder = { Text(stringResource(R.string.reminder_field_title_hint)) },
            isError = titleError,
            supportingText = if (titleError) {
                { Text(stringResource(R.string.error_title_required)) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.tasks.isNotEmpty()) {
            TaskChips(tasks = state.tasks, selected = fields.taskId, onSelect = actions.onTaskChange)
        }

        val date = fields.date
        DatePickerField(
            label = stringResource(R.string.reminder_field_date),
            text = date?.let { dateWithRelativeText(it, state.today) }.orEmpty(),
            date = date,
            bounds = DateBounds(min = state.today),
            onDateChange = actions.onDateChange,
            errorText = if (ReminderError.DATE_REQUIRED in state.errors) stringResource(R.string.error_date_required) else null,
        )
        DateShortcutChips(from = state.today, onPick = actions.onDateChange)
        OptionalTimeField(time = fields.time, onTimeChange = actions.onTimeChange)

        AdvanceDaysPicker(selected = fields.advanceDays, onSelect = actions.onAdvanceDaysChange)
        if (fields.time != null) {
            AdvanceMinutesPicker(selected = fields.advanceMinutes, onSelect = actions.onAdvanceMinutesChange)
        }

        OutlinedTextField(
            value = fields.note,
            onValueChange = actions.onNoteChange,
            label = { Text(stringResource(R.string.reminder_field_note)) },
            minLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskChips(tasks: List<Task>, selected: Long?, onSelect: (Long?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.reminder_field_task),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.reminder_no_task)) },
            )
            tasks.forEach { task ->
                FilterChip(
                    selected = selected == task.id,
                    onClick = { onSelect(task.id) },
                    label = { Text(task.name) },
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 1000)
@Composable
private fun ReminderFormScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    BitacoraTheme(dynamicColor = false) {
        ReminderFormScreen(
            state = ReminderFormUiState(
                loading = false,
                itemName = "Dentista",
                itemEmoji = "🦷",
                tasks = listOf(Task(id = 1, itemId = 1, name = "Control", advanceDays = 7)),
                fields = ReminderFormFields(
                    title = "Hora al dentista",
                    dateEpochDay = LocalDate.of(2026, 12, 5).toEpochDay(),
                    timeMinutes = 15 * 60 + 30,
                    advanceDays = 1,
                    advanceMinutes = 120,
                ),
                today = today,
            ),
            actions = ReminderFormActions(),
        )
    }
}
