package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import cl.francisco.bitacora.core.ui.DigitsOnlyInput
import cl.francisco.bitacora.core.ui.ThousandsSeparatorOutput

/**
 * Whole number shown with a dot every three digits ("45.400") while the ViewModel keeps only
 * the digits ("45400"). Changes made outside the field, like "Igual que la última vez", reach it.
 */
@Composable
fun GroupedNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    maxDigits: Int,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    suffix: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    val fieldState = rememberTextFieldState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    // ViewModel -> field.
    LaunchedEffect(value) {
        if (fieldState.text.toString() != value) fieldState.setTextAndPlaceCursorAtEnd(value)
    }
    // Field -> ViewModel.
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { latestOnValueChange(it) }
    }
    OutlinedTextField(
        state = fieldState,
        label = { Text(label) },
        prefix = prefix?.let { { Text(it) } },
        suffix = suffix?.let { { Text(it) } },
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        inputTransformation = DigitsOnlyInput.maxLengthTrim(maxDigits),
        outputTransformation = ThousandsSeparatorOutput,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = modifier.fillMaxWidth(),
    )
}
