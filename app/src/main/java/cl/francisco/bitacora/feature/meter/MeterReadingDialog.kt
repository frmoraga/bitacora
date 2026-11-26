package cl.francisco.bitacora.feature.meter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.DateBounds
import cl.francisco.bitacora.core.ui.components.DatePickerField
import cl.francisco.bitacora.core.ui.components.GroupedNumberField
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.meterFieldLabelOf
import cl.francisco.bitacora.core.ui.meterTextOf
import cl.francisco.bitacora.core.ui.meterUpdateLabelOf
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.usecase.MeterReadingError
import java.time.LocalDate

data class MeterReadingActions(
    val onClose: () -> Unit = {},
    val onValueChange: (String) -> Unit = {},
    val onDateChange: (LocalDate) -> Unit = {},
    val onSave: () -> Unit = {},
    val onSaveAnyway: () -> Unit = {},
    val onFixValue: () -> Unit = {},
)

@Composable
fun MeterReadingRoute(onClose: () -> Unit, viewModel: MeterReadingViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onClose() }
    MeterReadingDialog(
        state = state,
        actions = MeterReadingActions(
            onClose = onClose,
            onValueChange = viewModel::onValueChange,
            onDateChange = viewModel::onDateChange,
            onSave = viewModel::onSave,
            onSaveAnyway = viewModel::onSaveAnyway,
            onFixValue = viewModel::onFixValue,
        ),
    )
}

/** Content of the "Actualizar km" dialog destination: value and date, never in the future. */
@Composable
fun MeterReadingDialog(state: MeterReadingUiState, actions: MeterReadingActions, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(
                    text = meterUpdateLabelOf(state.unit),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                if (state.itemName.isNotEmpty()) {
                    Text(
                        text = state.itemName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.loading) return@Column
            ValueField(state, actions.onValueChange)
            DatePickerField(
                label = stringResource(R.string.entry_field_date),
                text = dateWithRelativeText(state.fields.date, state.today),
                date = state.fields.date,
                bounds = DateBounds(max = state.today),
                onDateChange = actions.onDateChange,
                errorText = if (MeterReadingError.FUTURE_DATE in state.errors) stringResource(R.string.error_future_date) else null,
            )
            if (state.errors.any { it == MeterReadingError.ITEM_NOT_FOUND || it == MeterReadingError.ITEM_HAS_NO_METER }) {
                Text(
                    text = stringResource(R.string.error_generic),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val lower = state.lowerThan
            if (lower != null) {
                LowerWarning(lower, state.unit, actions)
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = actions.onClose) { Text(stringResource(R.string.action_cancel)) }
                    TextButton(onClick = actions.onSave, enabled = !state.saving) { Text(stringResource(R.string.action_save)) }
                }
            }
        }
    }
}

@Composable
private fun ValueField(state: MeterReadingUiState, onValueChange: (String) -> Unit) {
    val last = state.last
    val negative = MeterReadingError.NEGATIVE_VALUE in state.errors
    GroupedNumberField(
        value = state.fields.value,
        onValueChange = onValueChange,
        label = meterFieldLabelOf(state.unit),
        maxDigits = MAX_DIGITS,
        suffix = state.unit,
        isError = state.valueMissing || negative,
        supportingText = when {
            state.valueMissing -> stringResource(R.string.error_value_required)
            negative -> stringResource(R.string.error_meter_negative)
            last != null -> stringResource(
                R.string.meter_last_reading,
                meterTextOf(last.value, state.unit),
                BitacoraFormats.shortDate(last.date),
            )
            else -> null
        },
    )
}

/** RF-16: a value lower than an earlier reading is allowed, after asking. */
@Composable
private fun LowerWarning(lower: MeterReading, unit: String?, actions: MeterReadingActions) {
    Text(
        text = stringResource(
            R.string.meter_lower_question,
            BitacoraFormats.shortDate(lower.date),
            meterTextOf(lower.value, unit),
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = actions.onFixValue) { Text(stringResource(R.string.action_fix)) }
        TextButton(onClick = actions.onSaveAnyway) { Text(stringResource(R.string.action_save_anyway)) }
    }
}

private const val MAX_DIGITS = 9

@Preview
@Composable
private fun MeterReadingDialogPreview() {
    val today = LocalDate.of(2026, 11, 19)
    BitacoraTheme(dynamicColor = false) {
        MeterReadingDialog(
            state = MeterReadingUiState(
                loading = false,
                itemName = "Auto",
                unit = "km",
                fields = MeterReadingFields(value = "49800", dateEpochDay = today.toEpochDay()),
                last = MeterReading(itemId = 1, date = LocalDate.of(2026, 7, 10), value = 45_400),
                today = today,
            ),
            actions = MeterReadingActions(),
        )
    }
}
