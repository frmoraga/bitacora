package cl.francisco.bitacora.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import cl.francisco.bitacora.domain.schedule.ReminderStatus

/** Material 3 has no warning role: an amber pair, the same with or without dynamic color. */
@Immutable
data class WarningColors(val container: Color, val onContainer: Color)

internal val LightWarning = WarningColors(container = Color(0xFFFFDDB3), onContainer = Color(0xFF291800))
internal val DarkWarning = WarningColors(container = Color(0xFF633F00), onContainer = Color(0xFFFFDDB3))

internal val LocalWarningColors = staticCompositionLocalOf { LightWarning }

@Immutable
data class StatusChipColors(val container: Color, val content: Color)

/** SPEC §5.7: overdue is critical, due today and soon are warnings, the rest neutral. */
@Composable
@ReadOnlyComposable
fun statusChipColors(status: ReminderStatus): StatusChipColors = when (status) {
    ReminderStatus.OVERDUE -> StatusChipColors(
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
    )
    ReminderStatus.DUE_TODAY, ReminderStatus.SOON -> LocalWarningColors.current.let {
        StatusChipColors(it.container, it.onContainer)
    }
    ReminderStatus.UP_TO_DATE, ReminderStatus.NO_ESTIMATE -> StatusChipColors(
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
