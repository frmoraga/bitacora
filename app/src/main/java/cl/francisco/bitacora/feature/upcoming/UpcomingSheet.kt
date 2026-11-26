package cl.francisco.bitacora.feature.upcoming

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.DateBounds
import cl.francisco.bitacora.core.ui.components.DatePickerModal
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.components.ReminderStatusChip
import cl.francisco.bitacora.core.ui.dueTextOf
import cl.francisco.bitacora.core.ui.meterUpdateLabelOf
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.domain.usecase.SnoozeOption
import java.time.LocalDate

data class UpcomingSheetActions(
    val onDismiss: () -> Unit = {},
    val onRecord: () -> Unit = {},
    val onOpenItem: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onUpdateMeter: () -> Unit = {},
    val onShowSnoozeOptions: () -> Unit = {},
    val onSnooze: (SnoozeOption) -> Unit = {},
    val onPickSnoozeDate: () -> Unit = {},
    val onSnoozeUntil: (LocalDate) -> Unit = {},
    val onMarkDone: () -> Unit = {},
    val onRequestDelete: () -> Unit = {},
    val onRequestStopReminding: () -> Unit = {},
    val onConfirm: () -> Unit = {},
)

/** The bottom sheet of a card, the snooze date picker and the confirmations (RF-14). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingOverlays(state: UpcomingUiState, selected: UpcomingReminder, actions: UpcomingSheetActions) {
    val sheet = state.sheet
    if (sheet != null) {
        ModalBottomSheet(onDismissRequest = actions.onDismiss) {
            SheetHeader(selected, state.today)
            when (sheet) {
                UpcomingSheet.ACTIONS -> ActionList(selected, actions)
                UpcomingSheet.SNOOZE -> SnoozeOptions(state.today, actions)
            }
        }
    }
    if (state.pickingSnoozeDate) {
        DatePickerModal(
            initial = null,
            // Snoozing moves the notices to a later day.
            bounds = DateBounds(min = state.today.plusDays(1)),
            onConfirm = actions.onSnoozeUntil,
            onDismiss = actions.onDismiss,
        )
    }
    when (state.confirm) {
        UpcomingConfirm.DELETE -> ConfirmDialog(
            title = stringResource(R.string.reminder_delete_title),
            text = stringResource(R.string.cannot_undo),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onDismiss,
        )
        UpcomingConfirm.STOP_REMINDING -> ConfirmDialog(
            title = stringResource(R.string.stop_reminding_title, selected.title),
            text = stringResource(R.string.stop_reminding_body),
            confirmLabel = stringResource(R.string.action_stop_reminding),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onDismiss,
        )
        null -> Unit
    }
}

@Composable
private fun SheetHeader(selected: UpcomingReminder, today: LocalDate) {
    Row(
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiAvatar(selected.emoji)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                text = selected.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = selected.item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            selected.due.date?.let { Text(dueTextOf(it, selected.reminder.dueTime, today), style = MaterialTheme.typography.bodyMedium) }
            MeterLines(selected, today)
        }
        ReminderStatusChip(selected.status)
    }
}

@Composable
private fun ActionList(selected: UpcomingReminder, actions: UpcomingSheetActions) {
    Column(modifier = Modifier.padding(bottom = 24.dp)) {
        SheetAction(Icons.Filled.Add, stringResource(R.string.action_record), actions.onRecord)
        if (selected.status.canSnooze) {
            SheetAction(Icons.Filled.DateRange, stringResource(R.string.action_snooze), actions.onShowSnoozeOptions)
        }
        if (selected.repeatsByMeter) {
            SheetAction(Icons.Filled.Edit, meterUpdateLabelOf(selected.item.meterUnit), actions.onUpdateMeter)
        }
        SheetAction(Icons.Filled.Info, stringResource(R.string.action_open_item), actions.onOpenItem)
        if (selected.reminder.source == ReminderSource.MANUAL) {
            SheetAction(Icons.Filled.Check, stringResource(R.string.action_mark_done), actions.onMarkDone)
            SheetAction(Icons.Filled.Edit, stringResource(R.string.action_edit), actions.onEdit)
            SheetAction(Icons.Filled.Delete, stringResource(R.string.action_delete), actions.onRequestDelete)
        } else {
            SheetAction(Icons.Filled.Close, stringResource(R.string.action_stop_reminding), actions.onRequestStopReminding)
        }
    }
}

@Composable
private fun SnoozeOptions(today: LocalDate, actions: UpcomingSheetActions) {
    Column(modifier = Modifier.padding(bottom = 24.dp)) {
        Text(
            text = stringResource(R.string.snooze_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .semantics { heading() },
        )
        SnoozeOption.entries.forEach { option ->
            val label = stringResource(
                R.string.format_two_parts,
                stringResource(option.labelRes()),
                BitacoraFormats.shortDate(option.until(today)),
            )
            SheetAction(Icons.Filled.DateRange, label) { actions.onSnooze(option) }
        }
        SheetAction(Icons.Filled.DateRange, stringResource(R.string.snooze_pick_date), actions.onPickSnoozeDate)
    }
}

private fun SnoozeOption.labelRes(): Int = when (this) {
    SnoozeOption.ONE_DAY -> R.string.snooze_one_day
    SnoozeOption.ONE_WEEK -> R.string.snooze_one_week
    SnoozeOption.ONE_MONTH -> R.string.snooze_one_month
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { Icon(icon, contentDescription = null) },
    ) {
        Text(label)
    }
}
