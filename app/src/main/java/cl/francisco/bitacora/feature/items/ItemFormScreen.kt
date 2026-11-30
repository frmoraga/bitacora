package cl.francisco.bitacora.feature.items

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
import androidx.compose.material.icons.filled.Close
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
import cl.francisco.bitacora.core.ui.components.EmojiSuggestions
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.SwitchRow
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.usecase.ItemError

@Composable
fun ItemFormRoute(
    onClose: () -> Unit,
    onSaved: (itemId: Long, created: Boolean) -> Unit,
    onUseTemplate: () -> Unit = {},
    viewModel: ItemFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saved = state.saved
    LaunchedEffect(saved) { if (saved != null) onSaved(saved.itemId, saved.created) }
    ItemFormScreen(
        state = state,
        onClose = onClose,
        onNameChange = viewModel::onNameChange,
        onCategoryChange = viewModel::onCategoryChange,
        onEmojiChange = viewModel::onEmojiChange,
        onNotesChange = viewModel::onNotesChange,
        onSave = viewModel::onSave,
        onHasMeterChange = viewModel::onHasMeterChange,
        onMeterChoiceChange = viewModel::onMeterChoiceChange,
        onMeterOtherChange = viewModel::onMeterOtherChange,
        onUseTemplate = onUseTemplate,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemFormScreen(
    state: ItemFormUiState,
    onClose: () -> Unit,
    onNameChange: (String) -> Unit,
    onCategoryChange: (Long) -> Unit,
    onEmojiChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onHasMeterChange: (Boolean) -> Unit = {},
    onMeterChoiceChange: (MeterChoice) -> Unit = {},
    onMeterOtherChange: (String) -> Unit = {},
    onUseTemplate: () -> Unit = {},
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.item_form_new_title else R.string.item_form_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    // "Desde plantilla" (section 9, "Formularios"): only while nothing was typed.
                    if (state.isNew && !state.hasChanges) {
                        TextButton(onClick = onUseTemplate) { Text(stringResource(R.string.action_use_template)) }
                    }
                },
            )
        },
        bottomBar = { FormSaveBar(onSave = onSave, enabled = !state.loading && !state.saving) },
    ) { innerPadding ->
        if (state.loading) return@Scaffold
        val fields = state.fields
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val nameError = when {
                ItemError.NAME_REQUIRED in state.errors -> stringResource(R.string.error_name_required)
                ItemError.NAME_TOO_LONG in state.errors -> stringResource(R.string.error_name_too_long, Item.NAME_MAX_LENGTH)
                else -> null
            }
            OutlinedTextField(
                value = fields.name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.item_form_name)) },
                placeholder = { Text(stringResource(R.string.item_form_name_hint)) },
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
                            onClick = { onCategoryChange(category.id) },
                            label = { Text(stringResource(R.string.format_emoji_name, category.emoji, category.name)) },
                        )
                    }
                }
                if (ItemError.CATEGORY_REQUIRED in state.errors) {
                    Text(
                        text = stringResource(R.string.error_category_required),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            val fallbackEmoji = state.selectedCategory?.emoji
            OutlinedTextField(
                value = fields.emoji,
                onValueChange = onEmojiChange,
                label = { Text(stringResource(R.string.item_form_emoji)) },
                placeholder = fallbackEmoji?.let { { Text(it) } },
                isError = ItemError.EMOJI_TOO_LONG in state.errors,
                supportingText = {
                    when {
                        ItemError.EMOJI_TOO_LONG in state.errors -> Text(stringResource(R.string.error_emoji_too_long))
                        fallbackEmoji != null -> Text(stringResource(R.string.item_form_emoji_hint, fallbackEmoji))
                        else -> Unit
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            EmojiSuggestions(selected = fields.emoji, onSelect = onEmojiChange)

            OutlinedTextField(
                value = fields.notes,
                onValueChange = onNotesChange,
                label = { Text(stringResource(R.string.item_form_notes)) },
                minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            MeterSection(state, onHasMeterChange, onMeterChoiceChange, onMeterOtherChange)
        }
    }

    if (confirmDiscard) {
        DiscardChangesDialog(
            onDiscard = {
                confirmDiscard = false
                onClose()
            },
            onKeepEditing = { confirmDiscard = false },
        )
    }
}

/** Optional meter with its unit (RF-01). Locked once the item has readings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeterSection(
    state: ItemFormUiState,
    onHasMeterChange: (Boolean) -> Unit,
    onMeterChoiceChange: (MeterChoice) -> Unit,
    onMeterOtherChange: (String) -> Unit,
) {
    val fields = state.fields
    val enabled = !state.meterLocked
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.item_form_meter),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        SwitchRow(
            text = stringResource(R.string.item_form_has_meter),
            supportingText = stringResource(R.string.item_form_has_meter_hint),
            checked = fields.meter != MeterChoice.NONE,
            onCheckedChange = onHasMeterChange,
            enabled = enabled,
        )
        if (fields.meter != MeterChoice.NONE) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                METER_CHOICES.forEach { (choice, label) ->
                    FilterChip(
                        selected = fields.meter == choice,
                        onClick = { onMeterChoiceChange(choice) },
                        label = { Text(stringResource(label)) },
                        enabled = enabled,
                    )
                }
            }
        }
        if (fields.meter == MeterChoice.OTHER) {
            val unitError = when {
                ItemError.METER_UNIT_REQUIRED in state.errors -> stringResource(R.string.error_meter_unit_required)
                ItemError.METER_UNIT_TOO_LONG in state.errors -> stringResource(R.string.error_name_too_long, Item.METER_UNIT_MAX_LENGTH)
                else -> null
            }
            OutlinedTextField(
                value = fields.meterOther,
                onValueChange = onMeterOtherChange,
                label = { Text(stringResource(R.string.item_form_meter_unit)) },
                placeholder = { Text(stringResource(R.string.item_form_meter_unit_hint)) },
                isError = unitError != null,
                supportingText = unitError?.let { { Text(it) } },
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val lockedError = ItemError.METER_UNIT_LOCKED in state.errors
        when {
            ItemError.METER_IN_USE in state.errors -> MeterMessage(stringResource(R.string.error_meter_in_use), isError = true)
            state.meterLocked || lockedError -> MeterMessage(stringResource(R.string.item_form_meter_locked), isError = lockedError)
        }
    }
}

@Composable
private fun MeterMessage(text: String, isError: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private val METER_CHOICES = listOf(
    MeterChoice.KM to R.string.item_form_meter_km,
    MeterChoice.HOURS to R.string.item_form_meter_hours,
    MeterChoice.OTHER to R.string.item_form_meter_other,
)

@Preview(showBackground = true)
@Composable
private fun ItemFormScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        ItemFormScreen(
            state = ItemFormUiState(
                loading = false,
                fields = ItemFormFields(name = "Auto", categoryId = 2, meter = MeterChoice.KM),
                categories = listOf(
                    Category(id = 1, name = "Hogar", emoji = "🏠"),
                    Category(id = 2, name = "Vehículos", emoji = "🚗"),
                    Category(id = 3, name = "Salud", emoji = "🩺"),
                ),
            ),
            onClose = {},
            onNameChange = {},
            onCategoryChange = {},
            onEmojiChange = {},
            onNotesChange = {},
            onSave = {},
        )
    }
}
