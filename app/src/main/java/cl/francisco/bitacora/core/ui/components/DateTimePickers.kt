package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import cl.francisco.bitacora.R
import java.time.LocalDate
import java.time.LocalTime

/** Dates a picker accepts, both ends included; null means open-ended. */
data class DateBounds(val min: LocalDate? = null, val max: LocalDate? = null) {
    fun contains(date: LocalDate): Boolean =
        (min == null || !date.isBefore(min)) && (max == null || !date.isAfter(max))

    fun containsYear(year: Int): Boolean =
        (min == null || year >= min.year) && (max == null || year <= max.year)
}

/**
 * Read-only field that opens a date picker when tapped. The calendar button is the same action
 * for TalkBack users.
 */
@Composable
fun DatePickerField(
    label: String,
    text: String,
    date: LocalDate?,
    bounds: DateBounds,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    errorText: String? = null,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { if (it is PressInteraction.Release) showPicker = true }
    }
    // TextFieldState rather than value/onValueChange: the older field never settles inside a
    // Dialog window in Robolectric, and this one is also used in the "Actualizar km" dialog.
    val fieldState = rememberTextFieldState(text)
    LaunchedEffect(text) {
        if (fieldState.text.toString() != text) fieldState.setTextAndPlaceCursorAtEnd(text)
    }
    OutlinedTextField(
        state = fieldState,
        readOnly = true,
        label = { Text(label) },
        trailingIcon = {
            IconButton(onClick = { showPicker = true }) {
                Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.action_choose_date))
            }
        },
        isError = errorText != null,
        supportingText = errorText?.let { { Text(it) } },
        interactionSource = interactions,
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = modifier.fillMaxWidth(),
    )
    if (showPicker) {
        DatePickerModal(
            initial = date,
            bounds = bounds,
            onConfirm = {
                onDateChange(it)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerModal(
    initial: LocalDate?,
    bounds: DateBounds,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.let { it.toEpochDay() * MILLIS_PER_DAY },
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                bounds.contains(LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, MILLIS_PER_DAY)))

            override fun isSelectableYear(year: Int) = bounds.containsYear(year)
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onConfirm(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY))) }
                        ?: onDismiss()
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

/** 24-hour time picker in a dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerModal(initial: LocalTime?, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val start = initial ?: LocalTime.of(9, 0)
    val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_choose_time)) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
