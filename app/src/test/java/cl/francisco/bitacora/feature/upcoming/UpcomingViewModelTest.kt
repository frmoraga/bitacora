package cl.francisco.bitacora.feature.upcoming

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.UpcomingGroup
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.SnoozeOption
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Upcoming (RF-13, RF-14). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class UpcomingViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var filterTask: Task
    private lateinit var auto: Reminder
    private lateinit var physio: Reminder
    private lateinit var dentist: Reminder

    @Before
    fun setUp() = runTest {
        app = TestApp()
        val shower = app.newItem("Filtro de ducha")
        filterTask = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = filterTask.id, date = d("10-05-2026")))
        auto = requireNotNull(app.autoReminder(filterTask)) // due 10-11-2026: overdue
        physio = app.newManualReminder(app.newItem("Kinesiólogo", "Salud"), "Sesión", d("22-11-2026"))
        dentist = app.newManualReminder(app.newItem("Dentista", "Salud"), "Control anual", d("01-03-2027"))
    }

    @After
    fun tearDown() = app.close()

    private fun viewModel() = UpcomingViewModel(
        SavedStateHandle(),
        app.observeUpcoming,
        app.snoozeReminder,
        app.completeReminder,
        app.deleteReminder,
        app.setTaskReminders,
        app.notificationControls,
        app.settings,
        app.items,
        app.time,
    )

    private suspend fun UpcomingViewModel.loaded() = uiState.first { !it.loading && it.sections.isNotEmpty() }

    @Test
    fun `groups by date and starts with Later collapsed`() = runTest {
        val vm = viewModel()
        val state = vm.loaded()
        assertEquals(
            listOf(UpcomingGroup.OVERDUE, UpcomingGroup.NEXT_7_DAYS, UpcomingGroup.LATER),
            state.sections.map { it.group },
        )
        assertEquals(listOf(auto.id), state.sections.first().reminders.map { it.reminder.id })
        assertFalse(state.laterExpanded)

        vm.onToggleLater()
        assertTrue(vm.uiState.first { it.laterExpanded }.laterExpanded)
    }

    @Test
    fun `snoozing from the sheet keeps the date and closes the sheet`() = runTest {
        val vm = viewModel()
        vm.loaded()
        vm.onSelect(auto.id)
        assertEquals(UpcomingSheet.ACTIONS, vm.uiState.first { it.sheet != null }.sheet)
        vm.onShowSnoozeOptions()
        assertEquals(UpcomingSheet.SNOOZE, vm.uiState.first { it.sheet == UpcomingSheet.SNOOZE }.sheet)

        vm.onSnooze(SnoozeOption.ONE_WEEK)

        val state = vm.uiState.first { it.selected == null }
        assertNull(state.sheet)
        val snoozed = requireNotNull(app.reminders.get(auto.id))
        assertEquals(d("26-11-2026"), snoozed.snoozedUntil)
        assertEquals(d("10-11-2026"), snoozed.dueDate)
    }

    @Test
    fun `a manual reminder is marked done and leaves the list`() = runTest {
        val vm = viewModel()
        vm.loaded()
        vm.onSelect(physio.id)
        vm.uiState.first { it.selected != null }
        vm.onMarkDone()

        val state = vm.uiState.first { s -> s.sections.none { it.group == UpcomingGroup.NEXT_7_DAYS } }
        assertNull(state.selected)
        assertEquals(ReminderState.DONE, app.reminders.get(physio.id)?.state)
    }

    @Test
    fun `deleting a manual reminder asks first`() = runTest {
        val vm = viewModel()
        vm.loaded()
        vm.onToggleLater()
        vm.onSelect(dentist.id)
        vm.uiState.first { it.selected != null }

        vm.onRequestDelete()
        val asking = vm.uiState.first { it.confirm != null }
        assertEquals(UpcomingConfirm.DELETE, asking.confirm)
        assertNull(asking.sheet)

        vm.onConfirm()
        vm.uiState.first { s -> s.sections.none { it.group == UpcomingGroup.LATER } }
        assertNull(app.reminders.get(dentist.id))
    }

    @Test
    fun `the notifications notice shows only once the permission was asked or notifications were turned off`() = runTest {
        val controls = app.notificationControls
        controls.enabled = false
        controls.runtimePermissionMissing = true
        val vm = viewModel()
        // Android 13+, never asked: no notice yet (RF-26 asks on the first saved reminder).
        assertFalse(vm.loaded().notificationsBlocked)

        app.settings.update { it.copy(notificationPermissionAsked = true) }
        assertTrue(vm.uiState.first { it.notificationsBlocked }.notificationsBlocked)

        controls.enabled = true
        vm.refreshNotificationAccess()
        assertFalse(vm.uiState.first { !it.notificationsBlocked }.notificationsBlocked)
    }

    @Test
    fun `notifications turned off in the system show the notice right away`() = runTest {
        app.notificationControls.enabled = false
        assertTrue(viewModel().uiState.first { !it.loading && it.notificationsBlocked }.notificationsBlocked)
    }

    @Test
    fun `asks for an export when the last backup is more than 30 days old`() = runTest {
        // The items of setUp were created today: no backup is due yet.
        val vm = viewModel()
        assertNull(vm.loaded().backupNotice)

        app.time.today = d("25-12-2026")
        assertEquals(BackupNotice.NEVER, viewModel().uiState.first { !it.loading && it.backupNotice != null }.backupNotice)

        app.settings.update { it.copy(lastBackupAt = d("20-12-2026").atStartOfDay(app.time.zone()).toInstant()) }
        assertNull(viewModel().uiState.first { !it.loading }.backupNotice)

        app.time.today = d("25-01-2027")
        assertEquals(BackupNotice.TOO_OLD, viewModel().uiState.first { !it.loading && it.backupNotice != null }.backupNotice)
    }

    @Test
    fun `stop reminding switches the task off`() = runTest {
        val vm = viewModel()
        vm.loaded()
        vm.onSelect(auto.id)
        vm.uiState.first { it.selected != null }
        vm.onRequestStopReminding()
        assertEquals(UpcomingConfirm.STOP_REMINDING, vm.uiState.first { it.confirm != null }.confirm)

        vm.onConfirm()

        vm.uiState.first { s -> s.sections.none { it.group == UpcomingGroup.OVERDUE } }
        assertFalse(requireNotNull(app.tasks.get(filterTask.id)).remindersEnabled)
        assertNull(app.autoReminder(filterTask))
    }
}
