package cl.francisco.bitacora.feature.templates

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import cl.francisco.bitacora.core.ui.components.CenteredMessage
import cl.francisco.bitacora.core.ui.components.DateBounds
import cl.francisco.bitacora.core.ui.components.DatePickerField
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.GroupedNumberField
import cl.francisco.bitacora.core.ui.components.TimeIntervalFields
import cl.francisco.bitacora.core.ui.components.twoLineTopBarHeight
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.meterFieldLabelOf
import cl.francisco.bitacora.core.ui.taskScheduleTextOf
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.CategorySuggestion
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.StartingQuestion
import cl.francisco.bitacora.domain.model.TemplateTask
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.StartingPointError
import java.time.LocalDate

/** Callbacks of "Punto de partida", grouped to keep the screen signature readable. */
data class StartingPointActions(
    val onClose: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onCategoryChange: (Long) -> Unit = {},
    val onNewCategoryChoose: () -> Unit = {},
    val onDateChange: (taskName: String, date: LocalDate?) -> Unit = { _, _ -> },
    val onMeterChange: (taskName: String, value: String) -> Unit = { _, _ -> },
    val onCurrentMeterChange: (String) -> Unit = {},
    val onIntervalValueChange: (taskName: String, value: String) -> Unit = { _, _ -> },
    val onIntervalUnitChange: (taskName: String, unit: IntervalUnit) -> Unit = { _, _ -> },
    val onMeterIntervalChange: (taskName: String, value: String) -> Unit = { _, _ -> },
    val onAdvanceDaysChange: (taskName: String, days: Int) -> Unit = { _, _ -> },
    val onSave: () -> Unit = {},
)

@Composable
fun StartingPointRoute(
    onClose: () -> Unit,
    onCreated: (itemId: Long) -> Unit,
    viewModel: StartingPointViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val created = state.createdItemId
    LaunchedEffect(created) { if (created != null) onCreated(created) }
    StartingPointScreen(
        state = state,
        actions = StartingPointActions(
            onClose = onClose,
            onNameChange = viewModel::onNameChange,
            onCategoryChange = viewModel::onCategoryChange,
            onNewCategoryChoose = viewModel::onNewCategoryChoose,
            onDateChange = viewModel::onDateChange,
            onMeterChange = viewModel::onMeterChange,
            onCurrentMeterChange = viewModel::onCurrentMeterChange,
            onIntervalValueChange = viewModel::onIntervalValueChange,
            onIntervalUnitChange = viewModel::onIntervalUnitChange,
            onMeterIntervalChange = viewModel::onMeterIntervalChange,
            onAdvanceDaysChange = viewModel::onAdvanceDaysChange,
            onSave = viewModel::onSave,
        ),
    )
}

/**
 * Name and category of the new item and, for each task, when it was last done and at what meter
 * (or when the document expires). Nothing is created until "Guardar" (RF-02).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartingPointScreen(state: StartingPointUiState, actions: StartingPointActions, modifier: Modifier = Modifier) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else actions.onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)
    val template = state.template

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                expandedHeight = twoLineTopBarHeight(),
                title = {
                    Column {
                        Text(stringResource(R.string.starting_point_title))
                        if (template != null) {
                            Text(
                                text = stringResource(R.string.format_emoji_name, template.emoji, template.name),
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
            )
        },
        bottomBar = {
            if (template != null) FormSaveBar(onSave = actions.onSave, enabled = !state.loading && !state.saving)
        },
    ) { innerPadding ->
        val fields = state.fields
        when {
            template == null && !state.loading -> CenteredMessage(
                text = stringResource(R.string.template_not_found),
                modifier = Modifier.padding(innerPadding),
            )
            template == null || fields == null -> Unit
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.starting_point_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NameAndCategory(state, fields, actions)
                template.askedTasks.forEach { task -> TaskQuestion(state, template, task, fields, actions) }
                template.meterUnit?.let { unit ->
                    GroupedNumberField(
                        value = fields.currentMeter,
                        onValueChange = actions.onCurrentMeterChange,
                        label = stringResource(R.string.starting_point_current_meter, meterFieldLabelOf(unit)),
                        maxDigits = MAX_METER_DIGITS,
                        suffix = unit,
                        supportingText = stringResource(R.string.starting_point_current_meter_hint),
                    )
                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameAndCategory(state: StartingPointUiState, fields: StartingPointFields, actions: StartingPointActions) {
    val nameError = when {
        StartingPointError.NAME_REQUIRED in state.errors -> stringResource(R.string.error_name_required)
        StartingPointError.NAME_TOO_LONG in state.errors -> stringResource(R.string.error_name_too_long, Item.NAME_MAX_LENGTH)
        else -> null
    }
    OutlinedTextField(
        value = fields.name,
        onValueChange = actions.onNameChange,
        label = { Text(stringResource(R.string.item_form_name)) },
        isError = nameError != null,
        supportingText = nameError?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.item_form_category),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.categories.forEach { category ->
                FilterChip(
                    selected = category.id == fields.categoryId,
                    onClick = { actions.onCategoryChange(category.id) },
                    label = { Text(stringResource(R.string.format_emoji_name, category.emoji, category.name)) },
                )
            }
            state.missingCategory?.let { missing ->
                FilterChip(
                    selected = fields.categoryId == null && fields.newCategory,
                    onClick = actions.onNewCategoryChoose,
                    label = {
                        val name = stringResource(R.string.format_emoji_name, missing.emoji, missing.name)
                        Text(stringResource(R.string.starting_point_new_category, name))
                    },
                )
            }
        }
        if (StartingPointError.CATEGORY_REQUIRED in state.errors) {
            Text(
                text = stringResource(R.string.error_category_required),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** One task: its repetition (with "Cambiar") and the optional answer, with the meter when it repeats by it. */
@Composable
private fun TaskQuestion(
    state: StartingPointUiState,
    template: ItemTemplate,
    task: TemplateTask,
    fields: StartingPointFields,
    actions: StartingPointActions,
) {
    val date = fields.date(task.name)
    val expiry = template.question == StartingQuestion.EXPIRY
    val wrong = task.name in state.wrongTasks
    val meter = fields.meters[task.name].orEmpty()
    val advanceDays = task.advanceDays ?: state.defaultAdvanceDays
    var open by rememberSaveable(task.name) { mutableStateOf(false) }
    // A wrong repetition stays open until it is fixed.
    val showChange = open || task.name in state.wrongRepetitions
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = task.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            Row(verticalAlignment = Alignment.CenterVertically) {
                val about = when {
                    expiry -> stringResource(R.string.starting_point_expiry_hint, advanceDays)
                    else -> taskScheduleTextOf(task.recurrence, template.meterUnit, advanceDays)
                        ?: stringResource(R.string.starting_point_no_repeat)
                }
                if (showChange) {
                    Spacer(Modifier.weight(1f))
                } else {
                    Text(
                        text = about,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(onClick = { open = !showChange }) {
                    Text(stringResource(if (showChange) R.string.starting_point_change_done else R.string.starting_point_change))
                }
            }
            if (showChange) {
                val change = fields.changes[task.name] ?: TaskChange.from(task, state.defaultAdvanceDays)
                TaskChangeFields(state, template, task, change, actions)
            }
            DatePickerField(
                label = stringResource(if (expiry) R.string.starting_point_expiry else R.string.starting_point_last_time),
                text = date?.let { dateWithRelativeText(it, state.today) }.orEmpty(),
                date = date,
                // Expiry dates may be ahead; the last time never is (SPEC §5.9).
                bounds = if (expiry) DateBounds() else DateBounds(max = state.today),
                onDateChange = { actions.onDateChange(task.name, it) },
                errorText = when {
                    !wrong -> null
                    date == null -> stringResource(R.string.error_meter_needs_date)
                    date.isAfter(state.today) -> stringResource(R.string.error_future_date)
                    else -> null
                },
            )
            if (date != null) {
                TextButton(onClick = { actions.onDateChange(task.name, null) }) { Text(stringResource(R.string.action_clear_date)) }
            }
            val unit = template.meterUnit
            if (!expiry && unit != null && task.recurrence.meter != null) {
                GroupedNumberField(
                    value = meter,
                    onValueChange = { actions.onMeterChange(task.name, it) },
                    label = stringResource(R.string.starting_point_meter_then, meterFieldLabelOf(unit)),
                    maxDigits = MAX_METER_DIGITS,
                    suffix = unit,
                )
            }
        }
    }
}

/** "Cambiar": the values of the template's repetition and the advance notice. */
@Composable
private fun TaskChangeFields(
    state: StartingPointUiState,
    template: ItemTemplate,
    task: TemplateTask,
    change: TaskChange,
    actions: StartingPointActions,
) {
    val wrong = task.name in state.wrongRepetitions
    if (template.question != StartingQuestion.EXPIRY) {
        if (task.recurrence.time != null) {
            TimeIntervalFields(
                value = change.intervalValue,
                unit = change.intervalUnit,
                onValueChange = { actions.onIntervalValueChange(task.name, it) },
                onUnitChange = { actions.onIntervalUnitChange(task.name, it) },
                isError = wrong && change.intervalValue.toIntOrNull() !in TimeInterval.VALID_RANGE,
            )
        }
        val unit = template.meterUnit
        if (unit != null && task.recurrence.meter != null) {
            val meterError = wrong && (change.meterInterval.toLongOrNull() ?: 0) <= 0
            GroupedNumberField(
                value = change.meterInterval,
                onValueChange = { actions.onMeterIntervalChange(task.name, it) },
                label = stringResource(R.string.repeat_every),
                maxDigits = MAX_METER_INTERVAL_DIGITS,
                suffix = unit,
                isError = meterError,
                supportingText = if (meterError) stringResource(R.string.error_meter_interval) else null,
            )
        }
    }
    AdvanceDaysPicker(selected = change.advanceDays, onSelect = { actions.onAdvanceDaysChange(task.name, it) })
    Text(
        text = stringResource(R.string.starting_point_change_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val MAX_METER_DIGITS = 9
private const val MAX_METER_INTERVAL_DIGITS = 7

@Preview(showBackground = true, heightDp = 1200)
@Composable
private fun StartingPointScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    val car = ItemTemplate(
        id = "car",
        name = "Auto",
        emoji = "🚗",
        category = CategorySuggestion("Vehículos", "🚗"),
        meterUnit = "km",
        tasks = listOf(
            TemplateTask("Cambio de aceite y filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS), 10_000), 14),
            TemplateTask("Revisión técnica", Recurrence(TimeInterval(12, IntervalUnit.MONTHS)), 30),
        ),
    )
    BitacoraTheme(dynamicColor = false) {
        StartingPointScreen(
            state = StartingPointUiState(
                loading = false,
                template = car,
                categories = listOf(Category(id = 1, name = "Hogar", emoji = "🏠"), Category(id = 2, name = "Vehículos", emoji = "🚗")),
                fields = StartingPointFields(
                    name = "Auto",
                    categoryId = 2,
                    dates = mapOf("Cambio de aceite y filtro" to LocalDate.of(2026, 7, 10).toEpochDay()),
                    meters = mapOf("Cambio de aceite y filtro" to "45400"),
                ),
                today = today,
            ),
            actions = StartingPointActions(),
        )
    }
}
