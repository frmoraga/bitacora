package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.time.DateShortcut
import java.time.LocalDate
import java.time.LocalTime

/** "1 semana", "1 mes", "3 meses", "6 meses", "1 año" counted from [from]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DateShortcutChips(from: LocalDate, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DateShortcut.entries.forEach { shortcut ->
            SuggestionChip(
                onClick = { onPick(shortcut.from(from)) },
                label = { Text(stringResource(shortcut.labelRes())) },
            )
        }
    }
}

private fun DateShortcut.labelRes(): Int = when (this) {
    DateShortcut.ONE_WEEK -> R.string.shortcut_one_week
    DateShortcut.ONE_MONTH -> R.string.shortcut_one_month
    DateShortcut.THREE_MONTHS -> R.string.shortcut_three_months
    DateShortcut.SIX_MONTHS -> R.string.shortcut_six_months
    DateShortcut.ONE_YEAR -> R.string.shortcut_one_year
}

/** Optional time of day: "Agregar hora", or the time with a button to remove it. */
@Composable
fun OptionalTimeField(time: LocalTime?, onTimeChange: (LocalTime?) -> Unit, modifier: Modifier = Modifier) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier) {
        if (time == null) {
            AssistChip(
                onClick = { showPicker = true },
                label = { Text(stringResource(R.string.action_add_time)) },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InputChip(
                    selected = true,
                    onClick = { showPicker = true },
                    label = { Text(stringResource(R.string.format_at_time, BitacoraFormats.time(time))) },
                )
                IconButton(onClick = { onTimeChange(null) }) {
                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_remove_time))
                }
            }
        }
    }
    if (showPicker) {
        TimePickerModal(
            initial = time,
            onConfirm = {
                onTimeChange(it)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}
