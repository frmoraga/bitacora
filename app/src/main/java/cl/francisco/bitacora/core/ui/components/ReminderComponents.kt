package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.statusLabelOf
import cl.francisco.bitacora.core.ui.theme.statusChipColors
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.schedule.ReminderStatus

/** Status as text on a colored background: never color alone (SPEC §5.7). */
@Composable
fun ReminderStatusChip(status: ReminderStatus, modifier: Modifier = Modifier) {
    val colors = statusChipColors(status)
    Surface(
        modifier = modifier,
        color = colors.container,
        contentColor = colors.content,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = statusLabelOf(status),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Advance notice choices of RF-05: the same day, 1, 3, 7, 14 or 30 days before. */
val ADVANCE_DAYS_OPTIONS = listOf(0, 1, 3, 7, 14, 30)

/**
 * Picks how many days before to notify. A value outside the usual options (from a template, say)
 * is shown as an extra selected chip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvanceDaysPicker(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.advance_days_title),
) {
    val options = (ADVANCE_DAYS_OPTIONS + selected).distinct().sorted()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { days ->
                FilterChip(
                    selected = days == selected,
                    onClick = { onSelect(days) },
                    label = {
                        Text(
                            if (days == 0) {
                                stringResource(R.string.advance_same_day)
                            } else {
                                pluralStringResource(R.plurals.advance_days_before, days, days)
                            },
                        )
                    },
                )
            }
        }
    }
}

/** Minutes before a timed reminder (SPEC §5.11): at the time, 15 or 30 minutes, 1, 2 or 3 hours. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvanceMinutesPicker(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.advance_minutes_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reminder.ADVANCE_MINUTES_OPTIONS.forEach { minutes ->
                FilterChip(
                    selected = minutes == selected,
                    onClick = { onSelect(minutes) },
                    label = {
                        Text(
                            when {
                                minutes == 0 -> stringResource(R.string.advance_at_time)
                                minutes < 60 -> stringResource(R.string.advance_minutes_before, minutes)
                                else -> pluralStringResource(R.plurals.advance_hours_before, minutes / 60, minutes / 60)
                            },
                        )
                    },
                )
            }
        }
    }
}
