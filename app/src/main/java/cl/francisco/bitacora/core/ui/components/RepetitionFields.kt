package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.intervalUnitLabelOf
import cl.francisco.bitacora.domain.model.IntervalUnit

/** "Cada [6] [días | semanas | meses | años]". Units agree with the typed number. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeIntervalFields(
    value: String,
    unit: IntervalUnit,
    onValueChange: (String) -> Unit,
    onUnitChange: (IntervalUnit) -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val count = value.toIntOrNull() ?: 2
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { typed -> onValueChange(typed.filter(Char::isDigit).take(3)) },
            label = { Text(stringResource(R.string.repeat_every)) },
            isError = isError,
            supportingText = if (isError) {
                { Text(stringResource(R.string.error_interval_range)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.width(160.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntervalUnit.entries.forEach { option ->
                FilterChip(
                    selected = option == unit,
                    onClick = { onUnitChange(option) },
                    label = { Text(intervalUnitLabelOf(option, count)) },
                )
            }
        }
    }
}

/** A row that toggles a switch; the whole row is the touch target. */
@Composable
fun SwitchRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onCheckedChange, enabled = enabled, role = Role.Switch)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            supportingText?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
