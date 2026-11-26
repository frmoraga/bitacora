package cl.francisco.bitacora.feature.upcoming

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.core.notifications.NotificationControls
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.BackupReminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.domain.schedule.UpcomingSection
import cl.francisco.bitacora.domain.usecase.CompleteReminder
import cl.francisco.bitacora.domain.usecase.DeleteReminder
import cl.francisco.bitacora.domain.usecase.ObserveUpcoming
import cl.francisco.bitacora.domain.usecase.SetTaskReminders
import cl.francisco.bitacora.domain.usecase.SnoozeOption
import cl.francisco.bitacora.domain.usecase.SnoozeReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Why Upcoming asks for an export (RF-29). */
enum class BackupNotice { TOO_OLD, NEVER }

/** What the bottom sheet of a card shows (section 9, "Próximos"). */
enum class UpcomingSheet { ACTIONS, SNOOZE }

/** Actions that ask first (RF-14). */
enum class UpcomingConfirm { DELETE, STOP_REMINDING }

data class UpcomingUiState(
    val loading: Boolean = true,
    val sections: List<UpcomingSection> = emptyList(),
    /** "Más adelante" starts collapsed. */
    val laterExpanded: Boolean = false,
    val selected: UpcomingReminder? = null,
    val sheet: UpcomingSheet? = null,
    val confirm: UpcomingConfirm? = null,
    val pickingSnoozeDate: Boolean = false,
    /** Notifications are off after being asked: show the notice with a way to turn them on (RF-26). */
    val notificationsBlocked: Boolean = false,
    /** RF-29: the last backup is more than 30 days old, or there is none yet. */
    val backupNotice: BackupNotice? = null,
    val today: LocalDate,
)

@HiltViewModel
class UpcomingViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeUpcoming: ObserveUpcoming,
    private val snoozeReminder: SnoozeReminder,
    private val completeReminder: CompleteReminder,
    private val deleteReminder: DeleteReminder,
    private val setTaskReminders: SetTaskReminders,
    private val controls: NotificationControls,
    settingsRepository: SettingsRepository,
    items: ItemRepository,
    private val time: TimeProvider,
) : ViewModel() {

    private val notificationsEnabled = MutableStateFlow(controls.notificationsEnabled())

    /** Before the first ask on Android 13+ the permission is simply missing: no notice yet. */
    private val notificationsBlocked = combine(notificationsEnabled, settingsRepository.settings) { enabled, settings ->
        !enabled && (settings.notificationPermissionAsked || !controls.needsRuntimePermission())
    }

    private val backupNotice = combine(settingsRepository.settings, items.observeAll(includeArchived = true)) { settings, all ->
        val firstItemAt = all.minOfOrNull { it.createdAt }
        when {
            !BackupReminder.isDue(settings.lastBackupAt, firstItemAt, time.today(), time.zone()) -> null
            settings.lastBackupAt == null -> BackupNotice.NEVER
            else -> BackupNotice.TOO_OLD
        }
    }

    private val notices = combine(notificationsBlocked, backupNotice) { blocked, backup -> Notices(blocked, backup) }

    private data class Notices(val notificationsBlocked: Boolean, val backup: BackupNotice?)

    // UI state that survives rotation and process death.
    private val laterExpanded = savedStateHandle.getStateFlow(KEY_LATER, false)
    private val selectedId = savedStateHandle.getStateFlow<Long?>(KEY_SELECTED, null)
    private val sheet = savedStateHandle.getStateFlow<String?>(KEY_SHEET, null)
    private val confirm = savedStateHandle.getStateFlow<String?>(KEY_CONFIRM, null)
    private val pickingDate = savedStateHandle.getStateFlow(KEY_PICKING_DATE, false)

    private val overlay = combine(selectedId, sheet, confirm, pickingDate) { id, sheetName, confirmName, picking ->
        Overlay(id, sheetName?.let(UpcomingSheet::valueOf), confirmName?.let(UpcomingConfirm::valueOf), picking)
    }

    private data class Overlay(val selectedId: Long?, val sheet: UpcomingSheet?, val confirm: UpcomingConfirm?, val pickingDate: Boolean)

    val uiState: StateFlow<UpcomingUiState> = combine(
        observeUpcoming.sections(),
        laterExpanded,
        overlay,
        notices,
    ) { sections, later, ov, fixedNotices ->
        // The selection goes away when its reminder leaves the list (recorded, done, deleted).
        val selected = ov.selectedId?.let { id -> sections.flatMap { it.reminders }.firstOrNull { it.reminder.id == id } }
        UpcomingUiState(
            loading = false,
            sections = sections,
            laterExpanded = later,
            selected = selected,
            sheet = ov.sheet.takeIf { selected != null },
            confirm = ov.confirm.takeIf { selected != null },
            pickingSnoozeDate = ov.pickingDate && selected != null,
            notificationsBlocked = fixedNotices.notificationsBlocked,
            backupNotice = fixedNotices.backup,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UpcomingUiState(today = time.today()))

    /** The user may have turned notifications on in the system settings. */
    fun refreshNotificationAccess() {
        notificationsEnabled.value = controls.notificationsEnabled()
    }

    fun onToggleLater() {
        savedStateHandle[KEY_LATER] = !laterExpanded.value
    }

    fun onSelect(reminderId: Long) {
        savedStateHandle[KEY_SELECTED] = reminderId
        savedStateHandle[KEY_SHEET] = UpcomingSheet.ACTIONS.name
    }

    /** Closes the sheet, dialogs and selection. */
    fun onDismiss() {
        savedStateHandle[KEY_SELECTED] = null
        savedStateHandle[KEY_SHEET] = null
        savedStateHandle[KEY_CONFIRM] = null
        savedStateHandle[KEY_PICKING_DATE] = false
    }

    fun onShowSnoozeOptions() {
        savedStateHandle[KEY_SHEET] = UpcomingSheet.SNOOZE.name
    }

    fun onSnooze(option: SnoozeOption) = act { snoozeReminder(it, option) }

    fun onPickSnoozeDate() {
        savedStateHandle[KEY_SHEET] = null
        savedStateHandle[KEY_PICKING_DATE] = true
    }

    fun onSnoozeUntil(date: LocalDate) = act { snoozeReminder(it, date) }

    fun onMarkDone() = act { completeReminder(it) }

    fun onRequestDelete() = askFirst(UpcomingConfirm.DELETE)

    fun onRequestStopReminding() = askFirst(UpcomingConfirm.STOP_REMINDING)

    fun onConfirm() {
        val selected = uiState.value.selected ?: return onDismiss()
        when (uiState.value.confirm) {
            UpcomingConfirm.DELETE -> act { deleteReminder(it) }
            // "Dejar de recordar" switches the task's reminders off (RF-14).
            UpcomingConfirm.STOP_REMINDING -> {
                val taskId = selected.reminder.taskId
                if (selected.reminder.source == ReminderSource.AUTO && taskId != null) {
                    act { setTaskReminders(taskId, enabled = false) }
                } else {
                    onDismiss()
                }
            }
            null -> onDismiss()
        }
    }

    private fun askFirst(confirmation: UpcomingConfirm) {
        savedStateHandle[KEY_SHEET] = null
        savedStateHandle[KEY_CONFIRM] = confirmation.name
    }

    /** Runs [action] on the selected reminder and closes everything. */
    private fun act(action: suspend (reminderId: Long) -> Any) {
        val id = selectedId.value ?: return
        onDismiss()
        viewModelScope.launch { action(id) }
    }

    private companion object {
        const val KEY_LATER = "laterExpanded"
        const val KEY_SELECTED = "selectedReminder"
        const val KEY_SHEET = "sheet"
        const val KEY_CONFIRM = "confirm"
        const val KEY_PICKING_DATE = "pickingSnoozeDate"
    }
}
