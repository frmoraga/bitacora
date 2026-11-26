package cl.francisco.bitacora.feature.entries

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.AttachmentThumbnail
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.core.ui.components.DateBounds
import cl.francisco.bitacora.core.ui.components.DatePickerField
import cl.francisco.bitacora.core.ui.components.DateShortcutChips
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.GroupedNumberField
import cl.francisco.bitacora.core.ui.components.OptionalTimeField
import cl.francisco.bitacora.core.ui.components.SuggestionChips
import cl.francisco.bitacora.core.ui.components.TimeIntervalFields
import cl.francisco.bitacora.core.ui.components.twoLineTopBarHeight
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.meterFieldLabelOf
import cl.francisco.bitacora.core.ui.meterText
import cl.francisco.bitacora.core.ui.meterTextOf
import cl.francisco.bitacora.core.ui.recurrenceTextOf
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryError
import androidx.compose.ui.platform.LocalResources
import java.time.LocalDate
import java.time.LocalTime

/** Callbacks of the entry form, grouped to keep the screen signature readable. */
data class EntryFormActions(
    val onClose: () -> Unit = {},
    val onTaskNameChange: (String) -> Unit = {},
    val onDateChange: (LocalDate) -> Unit = {},
    val onDescriptionChange: (String) -> Unit = {},
    val onOutcomeChange: (String) -> Unit = {},
    val onPlaceChange: (String) -> Unit = {},
    val onCostChange: (String) -> Unit = {},
    val onMeterChange: (String) -> Unit = {},
    val onSameAsLast: () -> Unit = {},
    val onNextModeChange: (NextReminderMode) -> Unit = {},
    val onRepeatValueChange: (String) -> Unit = {},
    val onRepeatUnitChange: (IntervalUnit) -> Unit = {},
    val onRepeatMeterChange: (String) -> Unit = {},
    val onOnceDateChange: (LocalDate) -> Unit = {},
    val onOnceTimeChange: (LocalTime?) -> Unit = {},
    val onPendingReminderCheckedChange: (Long, Boolean) -> Unit = { _, _ -> },
    val onEditRepetition: (taskId: Long) -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onPickImages: () -> Unit = {},
    val onPickPdf: () -> Unit = {},
    val onRemoveAttachment: (key: String) -> Unit = {},
    val onSave: () -> Unit = {},
)

@Composable
fun EntryFormRoute(
    onClose: () -> Unit,
    onEditRepetition: (taskId: Long) -> Unit,
    viewModel: EntryFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onClose() }
    // No permissions: the camera app writes through FileProvider and the pickers grant one file (SPEC §10).
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), viewModel::onPhotoTaken)
    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(Attachment.MAX_PER_ENTRY),
        viewModel::onImagesPicked,
    )
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::onPdfPicked)
    EntryFormScreen(
        state = state,
        actions = EntryFormActions(
            onClose = onClose,
            onTaskNameChange = viewModel::onTaskNameChange,
            onDateChange = viewModel::onDateChange,
            onDescriptionChange = viewModel::onDescriptionChange,
            onOutcomeChange = viewModel::onOutcomeChange,
            onPlaceChange = viewModel::onPlaceChange,
            onCostChange = viewModel::onCostChange,
            onMeterChange = viewModel::onMeterChange,
            onSameAsLast = viewModel::onSameAsLast,
            onNextModeChange = viewModel::onNextModeChange,
            onRepeatValueChange = viewModel::onRepeatValueChange,
            onRepeatUnitChange = viewModel::onRepeatUnitChange,
            onRepeatMeterChange = viewModel::onRepeatMeterChange,
            onOnceDateChange = viewModel::onOnceDateChange,
            onOnceTimeChange = viewModel::onOnceTimeChange,
            onPendingReminderCheckedChange = viewModel::onPendingReminderCheckedChange,
            onEditRepetition = onEditRepetition,
            onTakePhoto = {
                try {
                    takePicture.launch(viewModel.newCameraTarget())
                } catch (_: ActivityNotFoundException) {
                    viewModel.onCameraUnavailable()
                }
            },
            onPickImages = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickPdf = { pickPdf.launch(arrayOf(Attachment.MIME_PDF)) },
            onRemoveAttachment = viewModel::onRemoveAttachment,
            onSave = viewModel::onSave,
        ),
    )
}

/** Fields in the order of section 9: task, date, detail, outcome, place, cost, meter, attachments and next reminder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryFormScreen(
    state: EntryFormUiState,
    actions: EntryFormActions,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else actions.onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                expandedHeight = twoLineTopBarHeight(),
                title = {
                    Column {
                        Text(stringResource(if (state.isNew) R.string.entry_form_new_title else R.string.entry_form_edit_title))
                        if (state.itemName.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.format_emoji_name, state.itemEmoji, state.itemName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
            )
        },
        bottomBar = { FormSaveBar(onSave = actions.onSave, enabled = !state.loading && !state.saving && state.importing == 0) },
    ) { innerPadding ->
        val fields = state.fields ?: return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.errors.any { it in GENERIC_ERRORS }) {
                Text(
                    text = stringResource(R.string.error_generic),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            TaskField(state, fields.taskName, actions.onTaskNameChange)
            state.sameAsLast?.let {
                AssistChip(onClick = actions.onSameAsLast, label = { Text(stringResource(R.string.entry_form_same_as_last)) })
            }

            DatePickerField(
                label = stringResource(R.string.entry_field_date),
                text = dateWithRelativeText(fields.date, state.today),
                date = fields.date,
                // Entries are never in the future (SPEC §5.9).
                bounds = DateBounds(max = state.today),
                onDateChange = actions.onDateChange,
                errorText = if (EntryError.FUTURE_DATE in state.errors) stringResource(R.string.error_future_date) else null,
            )

            OutlinedTextField(
                value = fields.description,
                onValueChange = actions.onDescriptionChange,
                label = { Text(stringResource(R.string.entry_field_description)) },
                placeholder = { Text(stringResource(R.string.entry_form_description_hint)) },
                minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = fields.outcome,
                onValueChange = actions.onOutcomeChange,
                label = { Text(stringResource(R.string.entry_field_outcome)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            PlaceField(fields.place, state.placeSuggestions, actions.onPlaceChange)

            GroupedNumberField(
                value = fields.cost,
                onValueChange = actions.onCostChange,
                label = stringResource(R.string.entry_field_cost),
                maxDigits = MAX_COST_DIGITS,
                prefix = stringResource(R.string.currency_symbol),
                isError = EntryError.COST_OUT_OF_RANGE in state.errors,
                supportingText = if (EntryError.COST_OUT_OF_RANGE in state.errors) stringResource(R.string.error_cost_range) else null,
            )

            state.meterUnit?.let { unit -> MeterField(state, fields.meter, unit, actions.onMeterChange) }

            AttachmentsSection(state, actions)

            if (fields.taskName.isNotBlank()) {
                HorizontalDivider()
                NextReminderSection(state, fields, actions)
            }
        }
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

@Composable
private fun TaskField(state: EntryFormUiState, taskName: String, onTaskNameChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val required = EntryError.TASK_REQUIRED in state.errors
    OutlinedTextField(
        value = taskName,
        onValueChange = onTaskNameChange,
        label = { Text(stringResource(R.string.entry_field_task)) },
        placeholder = { Text(stringResource(R.string.entry_form_task_hint)) },
        isError = required,
        supportingText = when {
            required -> {
                { Text(stringResource(R.string.error_task_required)) }
            }
            state.createsTask -> {
                { Text(stringResource(R.string.entry_form_creates_task, taskName.trim())) }
            }
            else -> null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
    )
    if (focused || taskName.isBlank()) {
        SuggestionChips(suggestions = state.taskSuggestions, onPick = onTaskNameChange)
    }
}

@Composable
private fun PlaceField(place: String, suggestions: List<String>, onPlaceChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = place,
        onValueChange = onPlaceChange,
        label = { Text(stringResource(R.string.entry_field_place)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
    )
    if (focused) SuggestionChips(suggestions = suggestions, onPick = onPlaceChange)
}

/** The meter reading of the entry (RF-07); a value lower than an earlier one only warns. */
@Composable
private fun MeterField(state: EntryFormUiState, meter: String, unit: String, onMeterChange: (String) -> Unit) {
    val warning = state.meterWarning
    GroupedNumberField(
        value = meter,
        onValueChange = onMeterChange,
        label = meterFieldLabelOf(unit),
        maxDigits = MAX_METER_DIGITS,
        suffix = unit,
        isError = EntryError.NEGATIVE_METER in state.errors,
        supportingText = warning?.let {
            stringResource(R.string.meter_lower_warning, BitacoraFormats.shortDate(it.date), meterTextOf(it.value, unit))
        },
    )
}

/** Photos and PDFs (RF-19): what is attached, what is being processed and how to add more. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentsSection(state: EntryFormUiState, actions: EntryFormActions) {
    Text(
        text = stringResource(R.string.entry_field_attachments),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    if (state.attachments.isNotEmpty() || state.importing > 0) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.attachments.forEach { tile ->
                key(tile.key) { RemovableAttachment(tile, onRemove = { actions.onRemoveAttachment(tile.key) }) }
            }
            repeat(state.importing) { ProcessingAttachment() }
        }
    }
    if (state.canAddAttachments) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttachmentSource(R.drawable.ic_camera, R.string.attachment_camera, actions.onTakePhoto)
            AttachmentSource(R.drawable.ic_image, R.string.attachment_gallery, actions.onPickImages)
            AttachmentSource(R.drawable.ic_pdf, R.string.attachment_pdf, actions.onPickPdf)
        }
    } else {
        Text(
            text = stringResource(R.string.attachment_limit),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val notice = when {
        EntryError.TOO_MANY_ATTACHMENTS in state.errors -> stringResource(R.string.attachment_limit)
        else -> state.attachmentNotice?.let { noticeText(it) }
    }
    if (notice != null) {
        Text(text = notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun noticeText(notice: AttachmentNotice): String = when (notice) {
    is AttachmentNotice.TooLarge -> stringResource(R.string.attachment_too_large, notice.displayName)
    is AttachmentNotice.Unreadable -> stringResource(R.string.attachment_unreadable, notice.displayName)
    is AttachmentNotice.LimitReached -> if (notice.added == 0) {
        stringResource(R.string.attachment_limit)
    } else {
        pluralStringResource(R.plurals.attachment_limit_skipped, notice.added, notice.added)
    }
    AttachmentNotice.NoCamera -> stringResource(R.string.attachment_no_camera)
}

@Composable
private fun AttachmentSource(icon: Int, label: Int, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
    )
}

/** A thumbnail with its name and a button to take it out. */
@Composable
private fun RemovableAttachment(tile: AttachmentTile, onRemove: () -> Unit) {
    Column(modifier = Modifier.width(TILE_SIZE)) {
        Box {
            AttachmentThumbnail(tile, modifier = Modifier.size(TILE_SIZE))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.attachment_remove, tile.displayName))
                }
            }
        }
        Text(
            text = tile.displayName,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProcessingAttachment() {
    val description = stringResource(R.string.attachment_processing)
    Box(
        modifier = Modifier
            .size(TILE_SIZE)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

private val TILE_SIZE = 96.dp

/** RF-09: the computed date for a repeating task, or the choice for one that does not repeat. */
@Composable
private fun NextReminderSection(state: EntryFormUiState, fields: EntryFormFields, actions: EntryFormActions) {
    Text(
        text = stringResource(R.string.entry_next_reminder),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    val repeating = state.repeating
    if (repeating != null) {
        RepeatingSummary(repeating, state.meterUnit, onEditRepetition = { actions.onEditRepetition(repeating.taskId) })
    } else {
        NextReminderChoice(state, fields, actions)
    }
    if (state.pendingManual.isNotEmpty()) {
        Text(
            text = stringResource(R.string.entry_complete_reminders),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        state.pendingManual.forEach { pending ->
            val reminder = pending.reminder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = pending.checked,
                        role = Role.Checkbox,
                        onValueChange = { actions.onPendingReminderCheckedChange(reminder.id, it) },
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = pending.checked, onCheckedChange = null)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(reminder.title.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    reminder.dueDate?.let {
                        Text(
                            text = BitacoraFormats.shortDate(it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepeatingSummary(preview: RepeatingPreview, meterUnit: String?, onEditRepetition: () -> Unit) {
    val resources = LocalResources.current
    val recurrence = recurrenceTextOf(preview.recurrence, meterUnit).orEmpty()
    val dueDate = preview.dueDate
    val dueMeter = preview.dueMeter
    val text = when {
        !preview.remindersEnabled -> stringResource(R.string.entry_next_reminder_off, recurrence)
        dueDate != null && dueMeter != null -> stringResource(
            R.string.entry_next_reminder_date_or_meter,
            BitacoraFormats.shortDate(dueDate),
            resources.meterText(dueMeter, meterUnit),
        )
        dueDate != null -> stringResource(R.string.entry_next_reminder_date, BitacoraFormats.shortDate(dueDate))
        dueMeter != null -> stringResource(R.string.entry_next_reminder_meter, resources.meterText(dueMeter, meterUnit))
        else -> stringResource(R.string.entry_next_reminder_unknown, recurrence)
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
    TextButton(onClick = onEditRepetition) { Text(stringResource(R.string.entry_change_repetition)) }
}

@Composable
private fun NextReminderChoice(state: EntryFormUiState, fields: EntryFormFields, actions: EntryFormActions) {
    Column(modifier = Modifier.selectableGroup()) {
        NextReminderMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = fields.nextMode == mode,
                        onClick = { actions.onNextModeChange(mode) },
                        role = Role.RadioButton,
                    )
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = fields.nextMode == mode, onClick = null)
                Text(
                    text = stringResource(mode.labelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
    when (fields.nextMode) {
        NextReminderMode.NONE -> Unit
        NextReminderMode.REPEAT -> RepeatFields(state, fields, actions)
        NextReminderMode.ONCE -> {
            val onceDate = fields.onceDate
            DatePickerField(
                label = stringResource(R.string.entry_once_date),
                text = onceDate?.let { dateWithRelativeText(it, state.today) }.orEmpty(),
                date = onceDate,
                bounds = DateBounds(min = state.today),
                onDateChange = actions.onOnceDateChange,
                errorText = if (EntryError.INVALID_ONE_TIME_REMINDER in state.errors) {
                    stringResource(R.string.error_date_required)
                } else {
                    null
                },
            )
            DateShortcutChips(from = fields.date, onPick = actions.onOnceDateChange)
            OptionalTimeField(time = fields.onceTime, onTimeChange = actions.onOnceTimeChange)
        }
    }
}

/** "Repetir cada…": by time and, for items with a meter, optionally by meter too. */
@Composable
private fun RepeatFields(state: EntryFormUiState, fields: EntryFormFields, actions: EntryFormActions) {
    val invalid = EntryError.INVALID_RECURRENCE in state.errors
    val meterInvalid = invalid && fields.repeatMeter.isNotBlank() && (fields.repeatMeter.toLongOrNull() ?: 0) <= 0
    TimeIntervalFields(
        value = fields.repeatValue,
        unit = fields.repeatUnit,
        onValueChange = actions.onRepeatValueChange,
        onUnitChange = actions.onRepeatUnitChange,
        isError = invalid && !meterInvalid,
    )
    val unit = state.meterUnit ?: return
    GroupedNumberField(
        value = fields.repeatMeter,
        onValueChange = actions.onRepeatMeterChange,
        label = stringResource(R.string.entry_repeat_meter),
        maxDigits = MAX_INTERVAL_DIGITS,
        suffix = unit,
        isError = meterInvalid,
        supportingText = if (meterInvalid) stringResource(R.string.error_meter_interval) else null,
    )
}

private fun NextReminderMode.labelRes(): Int = when (this) {
    NextReminderMode.NONE -> R.string.entry_next_none
    NextReminderMode.REPEAT -> R.string.entry_next_repeat
    NextReminderMode.ONCE -> R.string.entry_next_once
}

/** Errors that do not belong to a single field. */
private val GENERIC_ERRORS = setOf(
    EntryError.ENTRY_NOT_FOUND,
    EntryError.ITEM_NOT_FOUND,
    EntryError.TASK_NOT_FOUND,
    EntryError.ITEM_HAS_NO_METER,
    EntryError.NEGATIVE_METER,
)

/** 999.999.999 is the highest cost (SPEC §5.9). */
private const val MAX_COST_DIGITS = 9

/** Same limits as the ViewModel. */
private const val MAX_METER_DIGITS = 9
private const val MAX_INTERVAL_DIGITS = 7

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun EntryFormScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    BitacoraTheme(dynamicColor = false) {
        EntryFormScreen(
            state = EntryFormUiState(
                loading = false,
                itemName = "Auto",
                itemEmoji = "🚗",
                meterUnit = "km",
                fields = EntryFormFields(
                    taskName = "Cambio de aceite",
                    dateEpochDay = today.toEpochDay(),
                    cost = "42990",
                    meter = "45400",
                ),
                sameAsLast = EntrySuggestions.LastValues("Lubricentro", 42_990),
                repeating = RepeatingPreview(
                    taskId = 1,
                    recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000),
                    remindersEnabled = true,
                    dueDate = today.plusMonths(6),
                    dueMeter = 55_400,
                ),
                today = today,
            ),
            actions = EntryFormActions(),
        )
    }
}

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun EntryFormChoicePreview() {
    val today = LocalDate.of(2026, 11, 19)
    BitacoraTheme(dynamicColor = false) {
        EntryFormScreen(
            state = EntryFormUiState(
                loading = false,
                itemName = "Médico general",
                itemEmoji = "🩺",
                fields = EntryFormFields(
                    taskName = "Consulta",
                    dateEpochDay = today.toEpochDay(),
                    nextMode = NextReminderMode.ONCE,
                    onceDateEpochDay = today.plusMonths(3).toEpochDay(),
                ),
                today = today,
            ),
            actions = EntryFormActions(),
        )
    }
}
