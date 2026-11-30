package cl.francisco.bitacora.feature.categories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.components.EmojiSuggestions
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.DiscardChangesDialog
import cl.francisco.bitacora.core.ui.components.FormSaveBar
import cl.francisco.bitacora.core.ui.components.SwitchRow
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.usecase.CategoryError

data class CategoryFormActions(
    val onClose: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onEmojiChange: (String) -> Unit = {},
    val onSensitiveChange: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDeleteRequest: () -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onDeleteDismiss: () -> Unit = {},
)

@Composable
fun CategoryFormRoute(onClose: () -> Unit, viewModel: CategoryFormViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.closed) { if (state.closed) onClose() }
    CategoryFormScreen(
        state = state,
        actions = CategoryFormActions(
            onClose = onClose,
            onNameChange = viewModel::onNameChange,
            onEmojiChange = viewModel::onEmojiChange,
            onSensitiveChange = viewModel::onSensitiveChange,
            onSave = viewModel::onSave,
            onDeleteRequest = viewModel::onDeleteRequest,
            onDeleteConfirm = viewModel::onDeleteConfirm,
            onDeleteDismiss = viewModel::onDeleteDismiss,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryFormScreen(state: CategoryFormUiState, actions: CategoryFormActions, modifier: Modifier = Modifier) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (state.hasChanges) confirmDiscard = true else actions.onClose() }
    BackHandler(enabled = state.hasChanges, onBack = requestClose)
    val name = state.fields.name.trim().ifEmpty { stringResource(R.string.category_form_edit_title) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.categories_new else R.string.category_form_edit_title)) },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val nameError = when {
                CategoryError.NAME_REQUIRED in state.errors -> stringResource(R.string.error_name_required)
                CategoryError.NAME_TOO_LONG in state.errors -> stringResource(R.string.error_name_too_long, Category.NAME_MAX_LENGTH)
                CategoryError.DUPLICATE_NAME in state.errors -> stringResource(R.string.error_category_duplicate)
                else -> null
            }
            OutlinedTextField(
                value = state.fields.name,
                onValueChange = actions.onNameChange,
                label = { Text(stringResource(R.string.category_name)) },
                isError = nameError != null,
                supportingText = nameError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            val emojiError = when {
                CategoryError.EMOJI_REQUIRED in state.errors -> stringResource(R.string.error_emoji_required)
                CategoryError.EMOJI_TOO_LONG in state.errors -> stringResource(R.string.error_emoji_too_long)
                else -> null
            }
            OutlinedTextField(
                value = state.fields.emoji,
                onValueChange = actions.onEmojiChange,
                label = { Text(stringResource(R.string.category_emoji)) },
                isError = emojiError != null,
                supportingText = emojiError?.let { { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            EmojiSuggestions(selected = state.fields.emoji, onSelect = actions.onEmojiChange)
            SwitchRow(
                text = stringResource(R.string.category_sensitive),
                supportingText = stringResource(R.string.category_sensitive_hint),
                checked = state.fields.sensitive,
                onCheckedChange = actions.onSensitiveChange,
            )
        }
    }

    when (val deletion = state.deletion) {
        CategoryDeletion.Confirm -> ConfirmDialog(
            title = stringResource(R.string.category_delete_title, name),
            text = stringResource(R.string.category_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = actions.onDeleteConfirm,
            onDismiss = actions.onDeleteDismiss,
        )
        is CategoryDeletion.Blocked -> AlertDialog(
            onDismissRequest = actions.onDeleteDismiss,
            title = { Text(stringResource(R.string.category_delete_blocked_title, name)) },
            text = { Text(pluralStringResource(R.plurals.category_delete_blocked_body, deletion.items, deletion.items)) },
            confirmButton = { TextButton(onClick = actions.onDeleteDismiss) { Text(stringResource(R.string.action_ok)) } },
        )
        null -> Unit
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

@Preview(showBackground = true)
@Composable
private fun CategoryFormScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        CategoryFormScreen(
            state = CategoryFormUiState(
                loading = false,
                isNew = false,
                fields = CategoryFormFields(name = "Salud", emoji = "🩺", sensitive = true),
            ),
            actions = CategoryFormActions(),
        )
    }
}
